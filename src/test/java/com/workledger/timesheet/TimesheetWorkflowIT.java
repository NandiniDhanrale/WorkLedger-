package com.workledger.timesheet;

import com.workledger.attendance.Attendance;
import com.workledger.attendance.AttendanceRepository;
import com.workledger.attendance.AttendanceStatus;
import com.workledger.common.exception.InvalidStateTransitionException;
import com.workledger.department.Department;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRole;
import com.workledger.policy.WorkPolicy;
import com.workledger.support.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.access.AccessDeniedException;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** End-to-end timesheet lifecycle on real PostgreSQL, plus concurrent approval. */
class TimesheetWorkflowIT extends BaseIntegrationTest {

    @Autowired
    private TimesheetService timesheetService;
    @Autowired
    private TimesheetRepository timesheetRepository;
    @Autowired
    private AttendanceRepository attendanceRepository;

    private record Fixture(Employee employee, Employee manager, LocalDate monday) {
    }

    private Fixture newFixture() {
        Department dept = newDepartment("Engineering");
        WorkPolicy policy = newPolicy("UTC");
        Employee manager = newEmployee("Vikram", EmployeeRole.MANAGER, dept, null, policy);
        Employee employee = newEmployee("Priya", EmployeeRole.EMPLOYEE, dept, manager, policy);
        LocalDate monday = LocalDate.now()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);

        // One completed 8-hour session per weekday of last week.
        ZoneId zone = ZoneId.of("UTC");
        for (int dow = 0; dow < 5; dow++) {
            LocalDate day = monday.plusDays(dow);
            Instant in = day.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant();
            Instant out = day.atTime(LocalTime.of(17, 30)).atZone(zone).toInstant();
            Attendance a = new Attendance();
            a.setEmployee(employee);
            a.setWorkDate(day);
            a.setClockInAt(in);
            a.setClockOutAt(out);
            a.setUnpaidBreakMinutes(30);
            a.setTotalWorkedMinutes(480);
            a.setRegularMinutes(480);
            a.setOvertimeMinutes(0);
            a.setStatus(AttendanceStatus.COMPLETED);
            attendanceRepository.save(a);
        }
        return new Fixture(employee, manager, monday);
    }

    @Test
    void fullLifecycleGenerateSubmitApprove() {
        Fixture fx = newFixture();

        Timesheet draft = timesheetService.generate(fx.employee().getId(), fx.monday());
        assertThat(draft.getStatus()).isEqualTo(TimesheetStatus.DRAFT);
        assertThat(draft.getEntries()).hasSize(5);
        assertThat(draft.getTotalWorkedMinutes()).isEqualTo(5 * 480);

        Timesheet submitted = timesheetService.submit(draft.getId(), fx.employee().getId());
        assertThat(submitted.getStatus()).isEqualTo(TimesheetStatus.SUBMITTED);

        assertThat(timesheetService.pendingForManager(fx.manager().getId()))
                .extracting(t -> t.getId())
                .contains(draft.getId());

        Timesheet approved = timesheetService.approve(draft.getId(), fx.manager().getId());
        assertThat(approved.getStatus()).isEqualTo(TimesheetStatus.APPROVED);
        assertThat(approved.getReviewedBy().getId()).isEqualTo(fx.manager().getId());

        // Approved timesheets are terminal: further review transitions are rejected.
        assertThatThrownBy(() -> timesheetService.approve(draft.getId(), fx.manager().getId()))
                .isInstanceOf(InvalidStateTransitionException.class);
        assertThatThrownBy(() -> timesheetService.reject(draft.getId(), fx.manager().getId(), "too late"))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void rejectThenReviseResubmits() {
        Fixture fx = newFixture();
        Timesheet draft = timesheetService.generate(fx.employee().getId(), fx.monday());
        timesheetService.submit(draft.getId(), fx.employee().getId());

        Timesheet rejected = timesheetService.reject(draft.getId(), fx.manager().getId(), "verify hours");
        assertThat(rejected.getStatus()).isEqualTo(TimesheetStatus.REJECTED);

        Timesheet revised = timesheetService.revise(draft.getId(), fx.employee().getId());
        assertThat(revised.getStatus()).isEqualTo(TimesheetStatus.DRAFT);

        Timesheet resubmitted = timesheetService.submit(draft.getId(), fx.employee().getId());
        assertThat(resubmitted.getStatus()).isEqualTo(TimesheetStatus.SUBMITTED);
    }

    @Test
    void employeeCannotSubmitAnotherEmployeesTimesheet() {
        Fixture fx = newFixture();
        Employee other = newEmployee("Marta", EmployeeRole.EMPLOYEE,
                fx.employee().getDepartment(), fx.manager(), fx.employee().getWorkPolicy());
        Timesheet draft = timesheetService.generate(fx.employee().getId(), fx.monday());
        assertThatThrownBy(() -> timesheetService.submit(draft.getId(), other.getId()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void concurrentApprovalsSerializeExactlyOneWinner() throws Exception {
        Fixture fx = newFixture();
        Timesheet draft = timesheetService.generate(fx.employee().getId(), fx.monday());
        timesheetService.submit(draft.getId(), fx.employee().getId());
        Long sheetId = draft.getId();
        Long managerId = fx.manager().getId();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger stateConflicts = new AtomicInteger();
        List<Future<?>> futures = List.of(
                pool.submit(() -> approve(ready, start, successes, stateConflicts, sheetId, managerId)),
                pool.submit(() -> approve(ready, start, successes, stateConflicts, sheetId, managerId)));
        ready.await();
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(stateConflicts.get()).isEqualTo(1);
        assertThat(timesheetRepository.findById(sheetId).orElseThrow().getStatus())
                .isEqualTo(TimesheetStatus.APPROVED);
    }

    private void approve(CountDownLatch ready, CountDownLatch start, AtomicInteger successes,
                         AtomicInteger stateConflicts, Long sheetId, Long managerId) {
        try {
            ready.countDown();
            start.await();
            timesheetService.approve(sheetId, managerId);
            successes.incrementAndGet();
        } catch (InvalidStateTransitionException ex) {
            stateConflicts.incrementAndGet();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
