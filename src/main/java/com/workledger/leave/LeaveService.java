package com.workledger.leave;

import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.InvalidStateTransitionException;
import com.workledger.common.exception.ResourceNotFoundException;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.List;

/**
 * Leave management. Working days are Monday-Friday. A request covering only
 * weekend days counts as zero working days and is rejected at validation.
 * Balances are deducted only when a request is approved, and never for UNPAID
 * leave. Rejected and cancelled requests are retained for history.
 */
@Service
public class LeaveService {

    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final EmployeeRepository employeeRepository;
    private final AuditService auditService;
    private final Clock clock;

    public LeaveService(LeaveRequestRepository leaveRequestRepository,
                        LeaveBalanceRepository leaveBalanceRepository,
                        EmployeeRepository employeeRepository,
                        AuditService auditService,
                        Clock clock) {
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.employeeRepository = employeeRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public LeaveRequest request(Long employeeId, LeaveType type, LocalDate startDate, LocalDate endDate, String reason) {
        if (startDate == null || endDate == null) {
            throw new BusinessRuleException("Start and end dates are required");
        }
        if (startDate.isAfter(endDate)) {
            throw new BusinessRuleException("Start date cannot occur after end date");
        }
        int workingDays = countWorkingDays(startDate, endDate);
        if (workingDays == 0) {
            throw new BusinessRuleException(
                    "The request covers only weekend days; at least one working day (Mon-Fri) is required");
        }
        if (!leaveRequestRepository.findOverlapping(employeeId, startDate, endDate).isEmpty()) {
            throw new BusinessRuleException("The request overlaps an existing pending or approved leave request");
        }

        Employee employee = requireEmployee(employeeId);
        LeaveRequest request = new LeaveRequest();
        request.setEmployee(employee);
        request.setLeaveType(type);
        request.setStartDate(startDate);
        request.setEndDate(endDate);
        request.setRequestedDays(workingDays);
        request.setReason(reason);
        request.setStatus(LeaveStatus.PENDING);

        LeaveRequest saved = leaveRequestRepository.save(request);
        auditService.record(employeeId, "LEAVE_SUBMITTED", "LEAVE_REQUEST", saved.getId(), null,
                LeaveStatus.PENDING.name(), "type=" + type + "; days=" + workingDays);
        return saved;
    }

    @Transactional
    public LeaveRequest approve(Long requestId, Long managerId) {
        LeaveRequest request = leaveRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found"));
        requireReviewAuthority(request, managerId);
        if (request.getStatus() != LeaveStatus.PENDING) {
            throw new InvalidStateTransitionException(
                    "Only a pending leave request can be approved (current: " + request.getStatus() + ")");
        }

        if (request.getLeaveType() != LeaveType.UNPAID) {
            deductBalance(request);
        }

        Employee manager = requireEmployee(managerId);
        request.setStatus(LeaveStatus.APPROVED);
        request.setReviewedBy(manager);
        request.setReviewedAt(clock.instant());
        LeaveRequest saved = leaveRequestRepository.save(request);
        auditService.record(managerId, "LEAVE_APPROVED", "LEAVE_REQUEST", saved.getId(),
                LeaveStatus.PENDING.name(), LeaveStatus.APPROVED.name(), null);
        return saved;
    }

    @Transactional
    public LeaveRequest reject(Long requestId, Long managerId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("A rejection reason is required");
        }
        LeaveRequest request = leaveRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found"));
        requireReviewAuthority(request, managerId);
        if (request.getStatus() != LeaveStatus.PENDING) {
            throw new InvalidStateTransitionException(
                    "Only a pending leave request can be rejected (current: " + request.getStatus() + ")");
        }

        Employee manager = requireEmployee(managerId);
        request.setStatus(LeaveStatus.REJECTED);
        request.setReviewedBy(manager);
        request.setReviewedAt(clock.instant());
        request.setRejectionReason(reason.trim());
        LeaveRequest saved = leaveRequestRepository.save(request);
        auditService.record(managerId, "LEAVE_REJECTED", "LEAVE_REQUEST", saved.getId(),
                LeaveStatus.PENDING.name(), LeaveStatus.REJECTED.name(), null);
        return saved;
    }

    @Transactional
    public LeaveRequest cancel(Long requestId, Long employeeId) {
        LeaveRequest request = leaveRequestRepository.findByIdForUpdate(requestId)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found"));
        if (!request.getEmployee().getId().equals(employeeId)) {
            throw new AccessDeniedException("You cannot cancel another employee's leave request");
        }
        if (request.getStatus() != LeaveStatus.PENDING) {
            throw new InvalidStateTransitionException(
                    "Only a pending leave request can be cancelled (current: " + request.getStatus() + ")");
        }
        request.setStatus(LeaveStatus.CANCELLED);
        LeaveRequest saved = leaveRequestRepository.save(request);
        auditService.record(employeeId, "LEAVE_CANCELLED", "LEAVE_REQUEST", saved.getId(),
                LeaveStatus.PENDING.name(), LeaveStatus.CANCELLED.name(), null);
        return saved;
    }

    /**
     * Deducts the requested days from the employee's balance for the year of the
     * start date. The balance row is locked (SELECT ... FOR UPDATE) so concurrent
     * approvals serialize and cannot overspend the balance.
     */
    private void deductBalance(LeaveRequest request) {
        int year = request.getStartDate().getYear();
        LeaveBalance balance = leaveBalanceRepository
                .findForUpdate(request.getEmployee().getId(), request.getLeaveType(), year)
                .orElseThrow(() -> new BusinessRuleException(
                        "No " + request.getLeaveType() + " leave balance configured for " + year));
        if (balance.getRemainingDays() < request.getRequestedDays()) {
            throw new BusinessRuleException("Insufficient leave balance: " + balance.getRemainingDays()
                    + " day(s) remaining, " + request.getRequestedDays() + " requested");
        }
        balance.setUsedDays(balance.getUsedDays() + request.getRequestedDays());
        leaveBalanceRepository.save(balance);
    }

    @Transactional(readOnly = true)
    public List<LeaveRequest> myRequests(Long employeeId) {
        return leaveRequestRepository.findDetailedByEmployee(employeeId);
    }

    @Transactional(readOnly = true)
    public List<LeaveRequest> pendingForManager(Long managerId) {
        return leaveRequestRepository.findByTeamAndStatus(managerId, LeaveStatus.PENDING);
    }

    @Transactional(readOnly = true)
    public List<LeaveRequest> teamRequests(Long managerId) {
        return leaveRequestRepository.findTeamRequests(managerId);
    }

    @Transactional(readOnly = true)
    public List<LeaveBalance> balances(Long employeeId, int year) {
        return leaveBalanceRepository.findByEmployeeIdAndBalanceYear(employeeId, year);
    }

    @Transactional(readOnly = true)
    public long countByStatus(LeaveStatus status) {
        return leaveRequestRepository.countByStatus(status);
    }

    @Transactional(readOnly = true)
    public LeaveRequest getById(Long id) {
        return leaveRequestRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Leave request not found"));
    }

    /** Admin: create or update a leave balance allocation. */
    @Transactional
    public LeaveBalance upsertBalance(Long employeeId, LeaveType type, int year, int totalDays) {
        if (totalDays < 0) {
            throw new BusinessRuleException("Total days cannot be negative");
        }
        Employee employee = requireEmployee(employeeId);
        java.util.Optional<LeaveBalance> existing = leaveBalanceRepository
                .findByEmployeeIdAndLeaveTypeAndBalanceYear(employeeId, type, year);
        LeaveBalance balance;
        if (existing.isPresent()) {
            balance = existing.get();
        } else {
            balance = new LeaveBalance();
            balance.setEmployee(employee);
            balance.setLeaveType(type);
            balance.setBalanceYear(year);
            balance.setUsedDays(0);
        }
        if (totalDays < balance.getUsedDays()) {
            throw new BusinessRuleException("Total days cannot be below the days already used ("
                    + balance.getUsedDays() + ")");
        }
        balance.setTotalDays(totalDays);
        return leaveBalanceRepository.save(balance);
    }

    private void requireReviewAuthority(LeaveRequest request, Long managerId) {
        Employee owner = request.getEmployee();
        if (owner.getId().equals(managerId)) {
            throw new AccessDeniedException("You cannot review your own leave request");
        }
        if (owner.getManager() == null || !owner.getManager().getId().equals(managerId)) {
            throw new AccessDeniedException("Only the employee's assigned manager can review this request");
        }
    }

    private int countWorkingDays(LocalDate start, LocalDate end) {
        int days = 0;
        LocalDate cursor = start;
        while (!cursor.isAfter(end)) {
            DayOfWeek dow = cursor.getDayOfWeek();
            if (dow != DayOfWeek.SATURDAY && dow != DayOfWeek.SUNDAY) {
                days++;
            }
            cursor = cursor.plusDays(1);
        }
        return days;
    }

    private Employee requireEmployee(Long employeeId) {
        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found"));
    }
}
