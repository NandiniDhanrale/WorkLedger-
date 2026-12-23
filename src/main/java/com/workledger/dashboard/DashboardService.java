package com.workledger.dashboard;

import com.workledger.attendance.Attendance;
import com.workledger.attendance.AttendanceRepository;
import com.workledger.attendance.AttendanceStatus;
import com.workledger.audit.AuditLog;
import com.workledger.audit.AuditService;
import com.workledger.department.DepartmentRepository;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import com.workledger.leave.LeaveBalanceRepository;
import com.workledger.leave.LeaveStatus;
import com.workledger.leave.LeaveRequestRepository;
import com.workledger.reporting.dto.DepartmentReportRow;
import com.workledger.reporting.ReportService;
import com.workledger.timesheet.Timesheet;
import com.workledger.timesheet.TimesheetRepository;
import com.workledger.timesheet.TimesheetStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/** Read-only aggregation behind the three role dashboards. All figures come from database queries. */
@Service
public class DashboardService {

    private final AttendanceRepository attendanceRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final TimesheetRepository timesheetRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final ReportService reportService;
    private final AuditService auditService;
    private final Clock clock;

    public DashboardService(AttendanceRepository attendanceRepository,
                            EmployeeRepository employeeRepository,
                            DepartmentRepository departmentRepository,
                            TimesheetRepository timesheetRepository,
                            LeaveRequestRepository leaveRequestRepository,
                            LeaveBalanceRepository leaveBalanceRepository,
                            ReportService reportService,
                            AuditService auditService,
                            Clock clock) {
        this.attendanceRepository = attendanceRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.timesheetRepository = timesheetRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.reportService = reportService;
        this.auditService = auditService;
        this.clock = clock;
    }

    public record EmployeeDashboard(
            Attendance activeSession,
            long todayWorkedMinutes,
            long weekWorkedMinutes,
            long weekOvertimeMinutes,
            List<?> leaveBalances,
            List<Attendance> recentAttendance,
            Timesheet latestTimesheet,
            boolean currentWeekTimesheetExists
    ) {
    }

    @Transactional(readOnly = true)
    public EmployeeDashboard employeeDashboard(Long employeeId) {
        LocalDate today = LocalDate.now(clock);
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        Attendance active = attendanceRepository.findOpenSession(employeeId).orElse(null);
        long todayMinutes = 0;
        long weekMinutes = 0;
        long weekOvertime = 0;
        List<Attendance> weekSessions = attendanceRepository
                .findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscClockInAtAsc(employeeId, monday, today);
        for (Attendance session : weekSessions) {
            if (session.getStatus() == AttendanceStatus.COMPLETED) {
                weekMinutes += nullSafe(session.getTotalWorkedMinutes());
                weekOvertime += nullSafe(session.getOvertimeMinutes());
                if (session.getWorkDate().equals(today)) {
                    todayMinutes += nullSafe(session.getTotalWorkedMinutes());
                }
            }
        }
        if (active != null) {
            long elapsed = Math.max(0, Duration.between(active.getClockInAt(), clock.instant()).toMinutes()
                    - active.getUnpaidBreakMinutes());
            if (active.getWorkDate().equals(today)) {
                todayMinutes += elapsed;
            }
            weekMinutes += elapsed;
        }

        List<Attendance> recent = attendanceRepository
                .findHistoryWithEmployee(employeeId, PageRequest.of(0, 7)).getContent();
        List<Timesheet> sheets = timesheetRepository.findDetailedByEmployee(employeeId);
        Timesheet latest = sheets.isEmpty() ? null : sheets.get(0);
        boolean currentWeekExists = timesheetRepository.existsByEmployeeIdAndWeekStartDate(employeeId, monday);

        return new EmployeeDashboard(active, todayMinutes, weekMinutes, weekOvertime,
                leaveBalanceRepository.findByEmployeeIdAndBalanceYear(employeeId, today.getYear()),
                recent, latest, currentWeekExists);
    }

    public record ManagerDashboard(
            long teamSize,
            List<Attendance> todayTeamAttendance,
            long presentToday,
            List<Timesheet> pendingTimesheets,
            List<?> pendingLeaveRequests,
            List<String> chartLabels,
            List<Long> chartMinutes
    ) {
    }

    @Transactional(readOnly = true)
    public ManagerDashboard managerDashboard(Long managerId) {
        LocalDate today = LocalDate.now(clock);
        LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));

        List<Employee> team = employeeRepository.findByManagerId(managerId);
        List<Attendance> todayAttendance = attendanceRepository.findTeamAttendanceForDate(managerId, today);
        long present = todayAttendance.size();

        List<Timesheet> pendingTimesheets = timesheetRepository.findByTeamAndStatus(managerId, TimesheetStatus.SUBMITTED);
        List<?> pendingLeaves = leaveRequestRepository.findByTeamAndStatus(managerId, LeaveStatus.PENDING);

        List<Object[]> totals = attendanceRepository.teamTotalsForRange(managerId, monday, today.plusDays(6));
        List<String> labels = totals.stream().map(r -> r[1] + " " + r[2]).toList();
        List<Long> minutes = totals.stream().map(r -> r[3] == null ? 0L : ((Number) r[3]).longValue()).toList();

        return new ManagerDashboard(team.size(), todayAttendance, present, pendingTimesheets, pendingLeaves,
                labels, minutes);
    }

    public record AdminDashboard(
            long activeEmployees,
            long departmentCount,
            long clockedInNow,
            long pendingTimesheetApprovals,
            long pendingLeaveApprovals,
            List<String> chartLabels,
            List<Long> chartMinutes,
            List<DepartmentReportRow> departmentBreakdown,
            List<AuditLog> recentAuditEvents
    ) {
    }

    @Transactional(readOnly = true)
    public AdminDashboard adminDashboard() {
        LocalDate today = LocalDate.now(clock);
        YearMonth month = YearMonth.from(today);

        List<Object[]> daily = attendanceRepository.dailyTotalsForRange(month.atDay(1), month.atEndOfMonth());
        List<String> labels = daily.stream().map(r -> r[0].toString()).toList();
        List<Long> minutes = daily.stream().map(r -> r[1] == null ? 0L : ((Number) r[1]).longValue()).toList();

        return new AdminDashboard(
                employeeRepository.countByActiveTrue(),
                departmentRepository.count(),
                attendanceRepository.countEmployeesCurrentlyClockedIn(),
                timesheetRepository.countByStatus(TimesheetStatus.SUBMITTED),
                leaveRequestRepository.countByStatus(LeaveStatus.PENDING),
                labels, minutes,
                reportService.departmentReport(today.getYear(), today.getMonthValue()),
                auditService.recent());
    }

    private long nullSafe(Integer value) {
        return value == null ? 0L : value;
    }
}
