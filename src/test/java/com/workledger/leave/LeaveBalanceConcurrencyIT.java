package com.workledger.leave;

import com.workledger.common.exception.BusinessRuleException;
import com.workledger.department.Department;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRole;
import com.workledger.policy.WorkPolicy;
import com.workledger.support.BaseIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two pending requests totalling more than the balance, approved concurrently:
 * pessimistic balance locking must serialize them so the balance can never
 * overspend.
 */
class LeaveBalanceConcurrencyIT extends BaseIntegrationTest {

    @Autowired
    private LeaveService leaveService;
    @Autowired
    private LeaveBalanceRepository leaveBalanceRepository;
    @Autowired
    private LeaveRequestRepository leaveRequestRepository;

    @Test
    void concurrentApprovalsCannotOverspendBalance() throws Exception {
        Department dept = newDepartment("Operations");
        WorkPolicy policy = newPolicy("UTC");
        Employee manager = newEmployee("Lena", EmployeeRole.MANAGER, dept, null, policy);
        Employee employee = newEmployee("Sofia", EmployeeRole.EMPLOYEE, dept, manager, policy);

        // Two non-overlapping 4-day requests; combined they exceed the 5-day balance.
        LocalDate base = LocalDate.now().plusDays(14).with(java.time.DayOfWeek.MONDAY);
        // Balances are keyed by the year of the request start date.
        leaveService.upsertBalance(employee.getId(), LeaveType.ANNUAL, base.getYear(), 5);

        LeaveRequest first = leaveService.request(employee.getId(), LeaveType.ANNUAL,
                base, base.plusDays(3), "first");
        LeaveRequest second = leaveService.request(employee.getId(), LeaveType.ANNUAL,
                base.plusDays(7), base.plusDays(10), "second");

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger successes = new AtomicInteger();
        AtomicInteger insufficient = new AtomicInteger();
        List<Future<?>> futures = List.of(
                pool.submit(() -> approve(ready, start, successes, insufficient, first.getId(), manager.getId())),
                pool.submit(() -> approve(ready, start, successes, insufficient, second.getId(), manager.getId())));
        ready.await();
        start.countDown();
        for (Future<?> f : futures) {
            f.get();
        }
        pool.shutdown();

        assertThat(successes.get()).isEqualTo(1);
        assertThat(insufficient.get()).isEqualTo(1);

        LeaveBalance balance = leaveBalanceRepository
                .findByEmployeeIdAndLeaveTypeAndBalanceYear(employee.getId(), LeaveType.ANNUAL, base.getYear())
                .orElseThrow();
        assertThat(balance.getUsedDays()).isEqualTo(4);
        assertThat(balance.getRemainingDays()).isEqualTo(1);

        long approved = leaveRequestRepository.findAll().stream()
                .filter(r -> r.getStatus() == LeaveStatus.APPROVED).count();
        assertThat(approved).isEqualTo(1);
    }

    private void approve(CountDownLatch ready, CountDownLatch start, AtomicInteger successes,
                         AtomicInteger insufficient, Long requestId, Long managerId) {
        try {
            ready.countDown();
            start.await();
            leaveService.approve(requestId, managerId);
            successes.incrementAndGet();
        } catch (BusinessRuleException ex) {
            if (ex.getMessage() != null && ex.getMessage().contains("Insufficient")) {
                insufficient.incrementAndGet();
            }
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
