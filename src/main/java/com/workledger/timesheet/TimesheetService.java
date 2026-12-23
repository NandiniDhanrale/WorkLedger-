package com.workledger.timesheet;

import com.workledger.attendance.Attendance;
import com.workledger.attendance.AttendanceService;
import com.workledger.attendance.AttendanceStatus;
import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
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
import java.time.temporal.TemporalAdjusters;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Weekly timesheet workflow. Weeks run Monday-Sunday. Entries are immutable
 * snapshots of attendance totals taken when the timesheet is generated or
 * revised, so approved reports remain historically consistent.
 */
@Service
public class TimesheetService {

    private final TimesheetRepository timesheetRepository;
    private final EmployeeRepository employeeRepository;
    private final AttendanceService attendanceService;
    private final AuditService auditService;
    private final Clock clock;

    public TimesheetService(TimesheetRepository timesheetRepository,
                            EmployeeRepository employeeRepository,
                            AttendanceService attendanceService,
                            AuditService auditService,
                            Clock clock) {
        this.timesheetRepository = timesheetRepository;
        this.employeeRepository = employeeRepository;
        this.attendanceService = attendanceService;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public Timesheet generate(Long employeeId, LocalDate weekStartDate) {
        validateMonday(weekStartDate);
        Employee employee = requireEmployee(employeeId);
        if (timesheetRepository.existsByEmployeeIdAndWeekStartDate(employeeId, weekStartDate)) {
            throw new DuplicateResourceException("A timesheet already exists for this week");
        }

        Timesheet timesheet = new Timesheet();
        timesheet.setEmployee(employee);
        timesheet.setWeekStartDate(weekStartDate);
        timesheet.setWeekEndDate(weekStartDate.plusDays(6));
        timesheet.setStatus(TimesheetStatus.DRAFT);
        rebuildEntries(timesheet);

        Timesheet saved = timesheetRepository.save(timesheet);
        auditService.record(employeeId, "TIMESHEET_CREATED", "TIMESHEET", saved.getId(), null,
                TimesheetStatus.DRAFT.name(), "weekStart=" + weekStartDate);
        return saved;
    }

    @Transactional
    public Timesheet submit(Long timesheetId, Long employeeId) {
        Timesheet timesheet = getOwned(timesheetId, employeeId);
        if (timesheet.getStatus() != TimesheetStatus.DRAFT) {
            throw new InvalidStateTransitionException(
                    "Only a draft timesheet can be submitted (current: " + timesheet.getStatus() + ")");
        }
        if (attendanceService.hasOpenSessionInRange(employeeId, timesheet.getWeekStartDate(), timesheet.getWeekEndDate())) {
            throw new BusinessRuleException("Incomplete attendance sessions in this week block submission");
        }
        if (timesheet.getEntries().isEmpty()) {
            throw new BusinessRuleException("Cannot submit a timesheet with no attendance entries");
        }

        timesheet.setStatus(TimesheetStatus.SUBMITTED);
        timesheet.setSubmittedAt(clock.instant());
        Timesheet saved = timesheetRepository.save(timesheet);
        auditService.record(employeeId, "TIMESHEET_SUBMITTED", "TIMESHEET", saved.getId(),
                TimesheetStatus.DRAFT.name(), TimesheetStatus.SUBMITTED.name(), null);
        return detailed(saved.getId());
    }

    @Transactional
    public Timesheet approve(Long timesheetId, Long managerId) {
        Timesheet timesheet = timesheetRepository.findByIdForUpdate(timesheetId)
                .orElseThrow(() -> new ResourceNotFoundException("Timesheet not found"));
        requireReviewAuthority(timesheet, managerId);
        if (timesheet.getStatus() != TimesheetStatus.SUBMITTED) {
            throw new InvalidStateTransitionException(
                    "Only a submitted timesheet can be approved (current: " + timesheet.getStatus() + ")");
        }

        Employee manager = requireEmployee(managerId);
        timesheet.setStatus(TimesheetStatus.APPROVED);
        timesheet.setReviewedAt(clock.instant());
        timesheet.setReviewedBy(manager);
        timesheet.setRejectionReason(null);
        Timesheet saved = timesheetRepository.save(timesheet);
        auditService.record(managerId, "TIMESHEET_APPROVED", "TIMESHEET", saved.getId(),
                TimesheetStatus.SUBMITTED.name(), TimesheetStatus.APPROVED.name(), null);
        return detailed(saved.getId());
    }

    @Transactional
    public Timesheet reject(Long timesheetId, Long managerId, String reason) {
        if (reason == null || reason.isBlank()) {
            throw new BusinessRuleException("A rejection reason is required");
        }
        Timesheet timesheet = timesheetRepository.findByIdForUpdate(timesheetId)
                .orElseThrow(() -> new ResourceNotFoundException("Timesheet not found"));
        requireReviewAuthority(timesheet, managerId);
        if (timesheet.getStatus() != TimesheetStatus.SUBMITTED) {
            throw new InvalidStateTransitionException(
                    "Only a submitted timesheet can be rejected (current: " + timesheet.getStatus() + ")");
        }

        Employee manager = requireEmployee(managerId);
        timesheet.setStatus(TimesheetStatus.REJECTED);
        timesheet.setReviewedAt(clock.instant());
        timesheet.setReviewedBy(manager);
        timesheet.setRejectionReason(reason.trim());
        Timesheet saved = timesheetRepository.save(timesheet);
        auditService.record(managerId, "TIMESHEET_REJECTED", "TIMESHEET", saved.getId(),
                TimesheetStatus.SUBMITTED.name(), TimesheetStatus.REJECTED.name(), null);
        return detailed(saved.getId());
    }

    /** Sends a rejected timesheet back to DRAFT and refreshes its attendance snapshot. */
    @Transactional
    public Timesheet revise(Long timesheetId, Long employeeId) {
        Timesheet timesheet = getOwned(timesheetId, employeeId);
        if (timesheet.getStatus() != TimesheetStatus.REJECTED) {
            throw new InvalidStateTransitionException(
                    "Only a rejected timesheet can be revised (current: " + timesheet.getStatus() + ")");
        }
        timesheet.setStatus(TimesheetStatus.DRAFT);
        timesheet.setSubmittedAt(null);
        timesheet.setReviewedAt(null);
        timesheet.setReviewedBy(null);
        timesheet.setRejectionReason(null);
        rebuildEntries(timesheet);
        Timesheet saved = timesheetRepository.save(timesheet);
        auditService.record(employeeId, "TIMESHEET_REVISED", "TIMESHEET", saved.getId(),
                TimesheetStatus.REJECTED.name(), TimesheetStatus.DRAFT.name(), null);
        return detailed(saved.getId());
    }

    @Transactional(readOnly = true)
    public Timesheet getVisible(Long timesheetId, Long requestorId) {
        Timesheet timesheet = timesheetRepository.findDetailedById(timesheetId)
                .orElseThrow(() -> new ResourceNotFoundException("Timesheet not found"));
        Long ownerId = timesheet.getEmployee().getId();
        Employee requestor = requireEmployee(requestorId);
        boolean isOwner = ownerId.equals(requestorId);
        boolean isManagerOfOwner = timesheet.getEmployee().getManager() != null
                && timesheet.getEmployee().getManager().getId().equals(requestorId);
        boolean isAdmin = requestor.getRole() == com.workledger.employee.EmployeeRole.ADMIN;
        if (!isOwner && !isManagerOfOwner && !isAdmin) {
            throw new AccessDeniedException("You cannot view this timesheet");
        }
        return timesheet;
    }

    @Transactional(readOnly = true)
    public List<Timesheet> myTimesheets(Long employeeId) {
        return timesheetRepository.findDetailedByEmployee(employeeId);
    }

    @Transactional(readOnly = true)
    public List<Timesheet> pendingForManager(Long managerId) {
        return timesheetRepository.findByTeamAndStatus(managerId, TimesheetStatus.SUBMITTED);
    }

    @Transactional(readOnly = true)
    public long countByStatus(TimesheetStatus status) {
        return timesheetRepository.countByStatus(status);
    }

    /** Snapshot of the week's completed attendance, one entry per work date. */
    private void rebuildEntries(Timesheet timesheet) {
        List<Attendance> sessions = attendanceService.weekSessions(
                timesheet.getEmployee().getId(), timesheet.getWeekStartDate(), timesheet.getWeekEndDate());

        Map<LocalDate, int[]> byDate = new LinkedHashMap<>();
        for (Attendance session : sessions) {
            if (session.getStatus() != AttendanceStatus.COMPLETED) {
                continue;
            }
            int[] totals = byDate.computeIfAbsent(session.getWorkDate(), d -> new int[3]);
            totals[0] += nullSafe(session.getTotalWorkedMinutes());
            totals[1] += nullSafe(session.getRegularMinutes());
            totals[2] += nullSafe(session.getOvertimeMinutes());
        }

        // Update the entry collection in place: rows keep their ids, so the
        // unique (timesheet, work_date) constraint is never tripped by a
        // delete+insert ordering conflict during flush.
        Map<LocalDate, TimesheetEntry> existingByDate = new LinkedHashMap<>();
        for (TimesheetEntry existing : timesheet.getEntries()) {
            existingByDate.put(existing.getWorkDate(), existing);
        }
        int total = 0;
        int regular = 0;
        int overtime = 0;
        for (var entry : byDate.entrySet()) {
            TimesheetEntry snapshot = existingByDate.remove(entry.getKey());
            if (snapshot == null) {
                snapshot = new TimesheetEntry();
                snapshot.setWorkDate(entry.getKey());
                timesheet.addEntry(snapshot);
            }
            snapshot.setTotalWorkedMinutes(entry.getValue()[0]);
            snapshot.setRegularMinutes(entry.getValue()[1]);
            snapshot.setOvertimeMinutes(entry.getValue()[2]);
            total += entry.getValue()[0];
            regular += entry.getValue()[1];
            overtime += entry.getValue()[2];
        }
        // Dates that no longer have completed attendance drop out of the snapshot.
        for (TimesheetEntry obsolete : existingByDate.values()) {
            timesheet.getEntries().remove(obsolete);
        }
        timesheet.setTotalWorkedMinutes(total);
        timesheet.setRegularMinutes(regular);
        timesheet.setOvertimeMinutes(overtime);
    }

    private Timesheet getOwned(Long timesheetId, Long employeeId) {
        Timesheet timesheet = timesheetRepository.findById(timesheetId)
                .orElseThrow(() -> new ResourceNotFoundException("Timesheet not found"));
        if (!timesheet.getEmployee().getId().equals(employeeId)) {
            throw new AccessDeniedException("You cannot modify another employee's timesheet");
        }
        return timesheet;
    }

    private void requireReviewAuthority(Timesheet timesheet, Long managerId) {
        Employee owner = timesheet.getEmployee();
        if (owner.getId().equals(managerId)) {
            throw new AccessDeniedException("You cannot review your own timesheet");
        }
        if (owner.getManager() == null || !owner.getManager().getId().equals(managerId)) {
            throw new AccessDeniedException("Only the employee's assigned manager can review this timesheet");
        }
    }

    private void validateMonday(LocalDate weekStartDate) {
        if (weekStartDate == null || weekStartDate.getDayOfWeek() != DayOfWeek.MONDAY) {
            throw new BusinessRuleException("Week start date must be a Monday");
        }
    }

    private int nullSafe(Integer value) {
        return value == null ? 0 : value;
    }

    /** Reloads with associations fetched so DTO mapping works after the transaction closes. */
    private Timesheet detailed(Long timesheetId) {
        return timesheetRepository.findDetailedById(timesheetId)
                .orElseThrow(() -> new ResourceNotFoundException("Timesheet not found"));
    }

    private Employee requireEmployee(Long employeeId) {
        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found"));
    }

    public static LocalDate mondayOf(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }
}
