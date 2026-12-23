package com.workledger.attendance;

import com.workledger.audit.AuditLogRepository;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.department.Department;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRole;
import com.workledger.policy.WorkPolicy;
import com.workledger.support.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Attendance behavior against real PostgreSQL, including true concurrency. */
class AttendanceConcurrencyIT extends BaseIntegrationTest {

    @Autowired
    private AttendanceService attendanceService;
    @Autowired
    private AttendanceRepository attendanceRepository;
    @Autowired
    private AuditLogRepository auditLogRepository;

    private Employee newStaff() {
        Department dept = newDepartment("Engineering");
        WorkPolicy policy = newPolicy("UTC");
        return newEmployee("Asha", EmployeeRole.EMPLOYEE, dept, null, policy);
    }

    @Test
    void clockInThenOutComputesMinutesAndWritesAudit() {
        Employee emp = newStaff();

        Attendance open = attendanceService.clockIn(emp.getId());
        assertThat(open.getStatus()).isEqualTo(AttendanceStatus.OPEN);
        assertThat(open.getWorkDate()).isNotNull();

        // Small positive duration; explicit zero break keeps numbers deterministic.
        Attendance closed = attendanceService.clockOut(emp.getId(), 0);
        assertThat(closed.getStatus()).isEqualTo(AttendanceStatus.COMPLETED);
        assertThat(closed.getTotalWorkedMinutes()).isNotNull();
        assertThat(closed.getRegularMinutes()).isEqualTo(closed.getTotalWorkedMinutes());
        assertThat(closed.getOvertimeMinutes()).isZero();

        assertThat(auditLogRepository.findTop10ByOrderByEventAtDesc())
                .extracting("action")
                .contains("CLOCK_IN", "CLOCK_OUT");
    }

    @Test
    void secondClockInRejected() {
        Employee emp = newStaff();
        attendanceService.clockIn(emp.getId());
        assertThatThrownBy(() -> attendanceService.clockIn(emp.getId()))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void clockOutWithoutSessionFails() {
        Employee emp = newStaff();
        assertThatThrownBy(() -> attendanceService.clockOut(emp.getId(), null))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void concurrentClockInsYieldExactlyOneSession() throws Exception {
        Employee emp = newStaff();
        int threads = 8;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<Boolean>> futures = new ArrayList<>();
        for (int i = 0; i < threads; i++) {
            futures.add(pool.submit(() -> {
                ready.countDown();
                start.await();
                try {
                    attendanceService.clockIn(emp.getId());
                    return true;
                } catch (DuplicateResourceException ex) {
                    return false; // expected losers: pre-check or partial unique index race
                }
            }));
        }
        ready.await();
        start.countDown();

        int successes = 0;
        for (Future<Boolean> future : futures) {
            if (future.get()) {
                successes++;
            }
        }
        pool.shutdown();

        assertThat(successes).isEqualTo(1);
        assertThat(attendanceRepository.findOpenSession(emp.getId())).isPresent();
    }

    @Test
    void duplicateOpenSessionInsertViolatesPartialUniqueIndex() {
        Employee emp = newStaff();
        jdbc.update("INSERT INTO attendance (employee_id, clock_in_at, work_date,"
                        + " unpaid_break_minutes, status, version) VALUES (?, now(), CURRENT_DATE, 0, 'OPEN', 0)",
                emp.getId());
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO attendance (employee_id, clock_in_at, work_date,"
                        + " unpaid_break_minutes, status, version) VALUES (?, now(), CURRENT_DATE, 0, 'OPEN', 0)",
                emp.getId()))
                .hasMessageContaining("uq_attendance_open_session");
        // a completed (clocked-out) session alongside the open one is legal
        jdbc.update("INSERT INTO attendance (employee_id, clock_in_at, clock_out_at, work_date,"
                        + " unpaid_break_minutes, total_worked_minutes, regular_minutes,"
                        + " overtime_minutes, status, version)"
                        + " VALUES (?, now() - interval '9 hours', now() - interval '30 minutes',"
                        + " CURRENT_DATE - 1, 30, 480, 480, 0, 'COMPLETED', 0)",
                emp.getId());
    }
}
