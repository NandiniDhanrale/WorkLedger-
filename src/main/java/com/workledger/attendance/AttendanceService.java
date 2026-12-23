package com.workledger.attendance;

import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.common.exception.ResourceNotFoundException;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import com.workledger.policy.WorkPolicy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.YearMonth;
import java.util.List;

/**
 * Clock-in/out with server-side timestamps. All instants are produced by the
 * injected {@link Clock}. The work date is derived from the clock-in instant in
 * the employee's policy timezone; overnight sessions belong entirely to the
 * date on which they started.
 *
 * Overtime policy (demonstration rules, not statutory payroll): after each
 * clock-out the day's completed sessions are re-allocated in chronological
 * order; net minutes up to the policy's overtime threshold count as regular,
 * the remainder as overtime. The threshold is applied to the day as a whole,
 * never to individual sessions.
 */
@Service
public class AttendanceService {

    private static final Logger log = LoggerFactory.getLogger(AttendanceService.class);

    private static final int DEFAULT_OVERTIME_THRESHOLD_MINUTES = 480;

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;
    private final AuditService auditService;
    private final Clock clock;

    public AttendanceService(AttendanceRepository attendanceRepository,
                             EmployeeRepository employeeRepository,
                             AuditService auditService,
                             Clock clock) {
        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public Attendance clockIn(Long employeeId) {
        Employee employee = requireEmployee(employeeId);
        if (attendanceRepository.findOpenSession(employeeId).isPresent()) {
            throw new DuplicateResourceException("An active attendance session already exists");
        }

        Instant now = clock.instant();
        Attendance attendance = new Attendance();
        attendance.setEmployee(employee);
        attendance.setClockInAt(now);
        attendance.setWorkDate(workDateFor(employee, now));
        attendance.setStatus(AttendanceStatus.OPEN);
        attendance.setUnpaidBreakMinutes(0);

        try {
            Attendance saved = attendanceRepository.saveAndFlush(attendance);
            auditService.record(employeeId, "CLOCK_IN", "ATTENDANCE", saved.getId(), null,
                    AttendanceStatus.OPEN.name(), null);
            return saved;
        } catch (DataIntegrityViolationException ex) {
            // The partial unique index rejected a concurrent duplicate clock-in.
            throw new DuplicateResourceException("An active attendance session already exists");
        }
    }

    @Transactional
    public Attendance clockOut(Long employeeId, Integer requestedBreakMinutes) {
        Employee employee = requireEmployee(employeeId);
        Attendance attendance = attendanceRepository.findOpenSessionForUpdate(employeeId)
                .orElseThrow(() -> new BusinessRuleException("No active attendance session to clock out from"));

        Instant now = clock.instant();
        if (!now.isAfter(attendance.getClockInAt())) {
            throw new BusinessRuleException("Clock-out must occur after clock-in");
        }

        long sessionMinutes = Duration.between(attendance.getClockInAt(), now).toMinutes();
        int breakMinutes = requestedBreakMinutes != null
                ? requestedBreakMinutes
                : defaultBreakMinutes(employee);
        if (breakMinutes < 0) {
            throw new BusinessRuleException("Unpaid break minutes cannot be negative");
        }
        if (breakMinutes > sessionMinutes) {
            throw new BusinessRuleException("Unpaid break minutes cannot exceed the session duration");
        }

        int totalMinutes = (int) sessionMinutes - breakMinutes;
        attendance.setClockOutAt(now);
        attendance.setUnpaidBreakMinutes(breakMinutes);
        attendance.setTotalWorkedMinutes(totalMinutes);
        attendance.setStatus(AttendanceStatus.COMPLETED);
        attendanceRepository.save(attendance);

        reallocateDay(employee, attendance.getWorkDate());

        auditService.record(employeeId, "CLOCK_OUT", "ATTENDANCE", attendance.getId(),
                AttendanceStatus.OPEN.name(), AttendanceStatus.COMPLETED.name(),
                "workedMinutes=" + totalMinutes);
        return attendance;
    }

    /**
     * Recomputes regular/overtime splits for every completed session of the day:
     * sessions in chronological order consume the daily overtime threshold first.
     */
    private void reallocateDay(Employee employee, LocalDate workDate) {
        List<Attendance> sessions = attendanceRepository
                .findByEmployeeIdAndWorkDateOrderByClockInAt(employee.getId(), workDate)
                .stream()
                .filter(a -> a.getStatus() == AttendanceStatus.COMPLETED)
                .toList();
        int threshold = overtimeThreshold(employee);
        int allocated = 0;
        for (Attendance session : sessions) {
            int sessionTotal = session.getTotalWorkedMinutes() == null ? 0 : session.getTotalWorkedMinutes();
            int regularAllowance = Math.max(threshold - allocated, 0);
            int regular = Math.min(regularAllowance, sessionTotal);
            session.setRegularMinutes(regular);
            session.setOvertimeMinutes(sessionTotal - regular);
            allocated += sessionTotal;
            attendanceRepository.save(session);
        }
    }

    @Transactional(readOnly = true)
    public Attendance activeSession(Long employeeId) {
        return attendanceRepository.findOpenSession(employeeId).orElse(null);
    }

    @Transactional(readOnly = true)
    public Page<Attendance> history(Long employeeId, Pageable pageable) {
        return attendanceRepository.findHistoryWithEmployee(employeeId, pageable);
    }

    @Transactional(readOnly = true)
    public List<Attendance> monthlyHistory(Long employeeId, YearMonth month) {
        return attendanceRepository.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscClockInAtAsc(
                employeeId, month.atDay(1), month.atEndOfMonth());
    }

    @Transactional(readOnly = true)
    public List<Attendance> weekSessions(Long employeeId, LocalDate weekStart, LocalDate weekEnd) {
        return attendanceRepository.findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscClockInAtAsc(
                employeeId, weekStart, weekEnd);
    }

    @Transactional(readOnly = true)
    public boolean hasOpenSessionInRange(Long employeeId, LocalDate from, LocalDate to) {
        return attendanceRepository.existsByEmployeeIdAndWorkDateBetweenAndStatus(
                employeeId, from, to, AttendanceStatus.OPEN);
    }

    @Transactional(readOnly = true)
    public List<Attendance> teamAttendanceForDate(Long managerId, LocalDate date) {
        return attendanceRepository.findTeamAttendanceForDate(managerId, date);
    }

    /** Open sessions that started on an earlier date — missing clock-out detection. */
    @Transactional(readOnly = true)
    public List<Attendance> staleOpenSessions(LocalDate today) {
        return attendanceRepository.findStaleOpenSessions(today);
    }

    @Transactional(readOnly = true)
    public long countCurrentlyClockedIn() {
        return attendanceRepository.countEmployeesCurrentlyClockedIn();
    }

    public LocalDate todayFor(Employee employee) {
        return LocalDate.now(clock.withZone(zoneOf(employee)));
    }

    public ZoneId zoneOf(Employee employee) {
        WorkPolicy policy = employee.getWorkPolicy();
        return policy != null ? ZoneId.of(policy.getTimezone()) : ZoneId.of("UTC");
    }

    private LocalDate workDateFor(Employee employee, Instant instant) {
        return instant.atZone(zoneOf(employee)).toLocalDate();
    }

    private int overtimeThreshold(Employee employee) {
        WorkPolicy policy = employee.getWorkPolicy();
        return policy != null ? policy.getOvertimeThresholdMinutes() : DEFAULT_OVERTIME_THRESHOLD_MINUTES;
    }

    private int defaultBreakMinutes(Employee employee) {
        WorkPolicy policy = employee.getWorkPolicy();
        return policy != null ? policy.getDefaultUnpaidBreakMinutes() : 0;
    }

    private Employee requireEmployee(Long employeeId) {
        return employeeRepository.findById(employeeId)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found"));
    }
}
