package com.workledger.leave;

import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.InvalidStateTransitionException;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.access.AccessDeniedException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveServiceTest {

    private static final Long EMPLOYEE_ID = 10L;
    private static final Long MANAGER_ID = 20L;
    // 2026-12-21 is a Monday; 12-25 is a Friday; 12-26/27 weekend.
    private static final LocalDate MON = LocalDate.of(2026, 12, 21);
    private static final LocalDate FRI = LocalDate.of(2026, 12, 25);
    private static final LocalDate SAT = LocalDate.of(2026, 12, 26);
    private static final LocalDate SUN = LocalDate.of(2026, 12, 27);
    private static final Long REQUEST_ID = 77L;

    @Mock
    private LeaveRequestRepository leaveRequestRepository;
    @Mock
    private LeaveBalanceRepository leaveBalanceRepository;
    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private AuditService auditService;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-28T09:00:00Z"), ZoneOffset.UTC);

    private LeaveService service;
    private Employee employee;
    private Employee manager;

    @BeforeEach
    void setUp() {
        service = new LeaveService(leaveRequestRepository, leaveBalanceRepository,
                employeeRepository, auditService, clock);

        manager = mock(Employee.class);
        lenient().when(manager.getId()).thenReturn(MANAGER_ID);

        employee = mock(Employee.class);
        lenient().when(employee.getId()).thenReturn(EMPLOYEE_ID);
        lenient().when(employee.getManager()).thenReturn(manager);

        lenient().when(employeeRepository.findById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return Optional.of(id.equals(EMPLOYEE_ID) ? employee : manager);
        });
        lenient().when(leaveRequestRepository.findOverlapping(anyLong(), any(), any()))
                .thenReturn(List.of());
        lenient().when(leaveRequestRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        lenient().when(leaveBalanceRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private LeaveRequest pendingRequest(int days) {
        LeaveRequest r = new LeaveRequest();
        r.setEmployee(employee);
        r.setLeaveType(LeaveType.ANNUAL);
        r.setStartDate(MON);
        r.setEndDate(MON.plusDays(days - 1L));
        r.setRequestedDays(days);
        r.setStatus(LeaveStatus.PENDING);
        return r;
    }

    private LeaveBalance balance(int total, int used) {
        LeaveBalance b = new LeaveBalance();
        b.setEmployee(employee);
        b.setLeaveType(LeaveType.ANNUAL);
        b.setBalanceYear(2026);
        b.setTotalDays(total);
        b.setUsedDays(used);
        return b;
    }

    @Test
    void rejectsWeekendOnlyRequests() {
        assertThatThrownBy(() -> service.request(EMPLOYEE_ID, LeaveType.ANNUAL, SAT, SUN, "trip"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("weekend");
    }

    @Test
    void rejectsStartAfterEnd() {
        assertThatThrownBy(() -> service.request(EMPLOYEE_ID, LeaveType.ANNUAL, FRI, MON, "x"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("after end date");
    }

    @Test
    void countsOnlyMondayToFridayAsWorkingDays() {
        // Mon 21st through Sun 27th = 5 working days
        LeaveRequest saved = service.request(EMPLOYEE_ID, LeaveType.ANNUAL, MON, SUN, "break");
        assertThat(saved.getRequestedDays()).isEqualTo(5);
        assertThat(saved.getStatus()).isEqualTo(LeaveStatus.PENDING);
    }

    @Test
    void rejectsOverlappingRequests() {
        when(leaveRequestRepository.findOverlapping(EMPLOYEE_ID, MON, FRI))
                .thenReturn(List.of(pendingRequest(5)));
        assertThatThrownBy(() -> service.request(EMPLOYEE_ID, LeaveType.SICK, MON, FRI, "x"))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("overlaps");
    }

    @Test
    void approveDeductsBalance() {
        LeaveRequest r = pendingRequest(3);
        LeaveBalance b = balance(20, 4);
        when(leaveRequestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(r));
        when(leaveBalanceRepository.findForUpdate(EMPLOYEE_ID, LeaveType.ANNUAL, 2026))
                .thenReturn(Optional.of(b));

        LeaveRequest result = service.approve(REQUEST_ID, MANAGER_ID);

        assertThat(result.getStatus()).isEqualTo(LeaveStatus.APPROVED);
        assertThat(b.getUsedDays()).isEqualTo(7);
        assertThat(b.getRemainingDays()).isEqualTo(13);
    }

    @Test
    void approveFailsWhenBalanceInsufficient() {
        LeaveRequest r = pendingRequest(5);
        LeaveBalance b = balance(20, 18); // 2 remaining
        when(leaveRequestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(r));
        when(leaveBalanceRepository.findForUpdate(EMPLOYEE_ID, LeaveType.ANNUAL, 2026))
                .thenReturn(Optional.of(b));

        assertThatThrownBy(() -> service.approve(REQUEST_ID, MANAGER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Insufficient leave balance");
        assertThat(b.getUsedDays()).isEqualTo(18); // unchanged
    }

    @Test
    void approveFailsWhenNoBalanceConfigured() {
        LeaveRequest r = pendingRequest(2);
        when(leaveRequestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(r));
        when(leaveBalanceRepository.findForUpdate(EMPLOYEE_ID, LeaveType.ANNUAL, 2026))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.approve(REQUEST_ID, MANAGER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("No ANNUAL leave balance");
    }

    @Test
    void unpaidLeaveNeverTouchesBalances() {
        LeaveRequest r = pendingRequest(2);
        r.setLeaveType(LeaveType.UNPAID);
        when(leaveRequestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(r));

        LeaveRequest result = service.approve(REQUEST_ID, MANAGER_ID);

        assertThat(result.getStatus()).isEqualTo(LeaveStatus.APPROVED);
        verify(leaveBalanceRepository, never()).findForUpdate(anyLong(), any(), anyInt());
    }

    @Test
    void approveRequiresPendingStatus() {
        LeaveRequest r = pendingRequest(2);
        r.setStatus(LeaveStatus.APPROVED);
        when(leaveRequestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(r));
        assertThatThrownBy(() -> service.approve(REQUEST_ID, MANAGER_ID))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void managerCannotReviewOwnRequest() {
        LeaveRequest r = pendingRequest(2);
        r.setEmployee(manager); // manager requests leave; approving would be self-review
        when(leaveRequestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(r));
        assertThatThrownBy(() -> service.approve(REQUEST_ID, MANAGER_ID))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("own leave request");
    }

    @Test
    void unrelatedManagerCannotApprove() {
        LeaveRequest r = pendingRequest(2);
        when(leaveRequestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(r));
        assertThatThrownBy(() -> service.approve(REQUEST_ID, 999L))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("assigned manager");
    }

    @Test
    void rejectRequiresReason() {
        assertThatThrownBy(() -> service.reject(REQUEST_ID, MANAGER_ID, null))
                .isInstanceOf(BusinessRuleException.class);
    }

    @Test
    void cancelAllowedOnlyForOwnerAndPending() {
        LeaveRequest r = pendingRequest(2);
        when(leaveRequestRepository.findByIdForUpdate(REQUEST_ID)).thenReturn(Optional.of(r));

        assertThatThrownBy(() -> service.cancel(REQUEST_ID, 999L))
                .isInstanceOf(AccessDeniedException.class);

        LeaveRequest result = service.cancel(REQUEST_ID, EMPLOYEE_ID);
        assertThat(result.getStatus()).isEqualTo(LeaveStatus.CANCELLED);
    }

    @Test
    void upsertBalanceCannotDropBelowUsedDays() {
        LeaveBalance existing = balance(20, 6);
        when(leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndBalanceYear(
                EMPLOYEE_ID, LeaveType.ANNUAL, 2026)).thenReturn(Optional.of(existing));

        assertThatThrownBy(() -> service.upsertBalance(EMPLOYEE_ID, LeaveType.ANNUAL, 2026, 5))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("below the days already used");
    }

    @Test
    void upsertBalanceCreatesNewAllocation() {
        when(leaveBalanceRepository.findByEmployeeIdAndLeaveTypeAndBalanceYear(
                EMPLOYEE_ID, LeaveType.SICK, 2027)).thenReturn(Optional.empty());

        LeaveBalance saved = service.upsertBalance(EMPLOYEE_ID, LeaveType.SICK, 2027, 12);

        assertThat(saved.getTotalDays()).isEqualTo(12);
        assertThat(saved.getUsedDays()).isEqualTo(0);
        assertThat(saved.getRemainingDays()).isEqualTo(12);
    }
}
