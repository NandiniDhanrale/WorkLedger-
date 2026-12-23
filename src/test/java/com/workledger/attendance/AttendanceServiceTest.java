package com.workledger.attendance;

import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import com.workledger.policy.WorkPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AttendanceServiceTest {

    private static final ZoneId UTC = ZoneId.of("UTC");
    private static final Instant NOW = Instant.parse("2026-12-23T10:00:00Z");
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 23);
    private static final Long EMPLOYEE_ID = 42L;

    @Mock
    private AttendanceRepository attendanceRepository;
    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private AuditService auditService;

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);

    private AttendanceService service;
    private Employee employee;
    private WorkPolicy policy;

    @BeforeEach
    void setUp() {
        service = new AttendanceService(attendanceRepository, employeeRepository, auditService, clock);

        policy = new WorkPolicy();
        policy.setTimezone("UTC");
        policy.setStandardDailyMinutes(480);
        policy.setOvertimeThresholdMinutes(480);
        policy.setStandardWeeklyDays(5);
        policy.setDefaultUnpaidBreakMinutes(30);

        employee = mock(Employee.class);
        lenient().when(employee.getId()).thenReturn(EMPLOYEE_ID);
        lenient().when(employee.getWorkPolicy()).thenReturn(policy);
        lenient().when(employeeRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
    }

    private Attendance openSession(Instant clockIn) {
        Attendance a = new Attendance();
        a.setEmployee(employee);
        a.setClockInAt(clockIn);
        a.setWorkDate(clockIn.atZone(UTC).toLocalDate());
        a.setStatus(AttendanceStatus.OPEN);
        a.setUnpaidBreakMinutes(0);
        return a;
    }

    private Attendance completed(Instant clockIn, int breakMinutes, int total) {
        Attendance a = new Attendance();
        a.setEmployee(employee);
        a.setClockInAt(clockIn);
        a.setClockOutAt(clockIn.plusSeconds((total + breakMinutes) * 60L));
        a.setWorkDate(clockIn.atZone(UTC).toLocalDate());
        a.setUnpaidBreakMinutes(breakMinutes);
        a.setTotalWorkedMinutes(total);
        a.setStatus(AttendanceStatus.COMPLETED);
        return a;
    }

    @Test
    void clockInRejectsDuplicateOpenSession() {
        when(attendanceRepository.findOpenSession(EMPLOYEE_ID)).thenReturn(Optional.of(openSession(NOW)));
        assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("active attendance session");
    }

    @Test
    void clockInMapsConcurrentInsertRaceToDuplicate() {
        when(attendanceRepository.findOpenSession(EMPLOYEE_ID)).thenReturn(Optional.empty());
        when(attendanceRepository.saveAndFlush(any()))
                .thenThrow(new DataIntegrityViolationException("uq_attendance_open_session"));
        assertThatThrownBy(() -> service.clockIn(EMPLOYEE_ID))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void clockInSetsWorkDateInEmployeeTimezone() {
        WorkPolicy kolkata = new WorkPolicy();
        kolkata.setTimezone("Asia/Kolkata");
        kolkata.setOvertimeThresholdMinutes(480);
        kolkata.setDefaultUnpaidBreakMinutes(30);
        when(employee.getWorkPolicy()).thenReturn(kolkata);
        when(attendanceRepository.findOpenSession(EMPLOYEE_ID)).thenReturn(Optional.empty());
        when(attendanceRepository.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));

        // 2026-12-23T10:00Z == 15:30 IST on the same calendar day
        Attendance saved = service.clockIn(EMPLOYEE_ID);
        assertThat(saved.getWorkDate()).isEqualTo(TODAY);
        assertThat(saved.getStatus()).isEqualTo(AttendanceStatus.OPEN);
        assertThat(saved.getClockInAt()).isEqualTo(NOW);
    }

    @Test
    void clockOutRejectsMissingSession() {
        when(attendanceRepository.findOpenSessionForUpdate(EMPLOYEE_ID)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.clockOut(EMPLOYEE_ID, null))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("No active attendance session");
    }

    @Test
    void clockOutRejectsNegativeBreak() {
        when(attendanceRepository.findOpenSessionForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(openSession(NOW.minusSeconds(3600))));
        assertThatThrownBy(() -> service.clockOut(EMPLOYEE_ID, -5))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("negative");
    }

    @Test
    void clockOutRejectsBreakExceedingDuration() {
        when(attendanceRepository.findOpenSessionForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(openSession(NOW.minusSeconds(1800)))); // 30-minute session
        assertThatThrownBy(() -> service.clockOut(EMPLOYEE_ID, 45))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("exceed");
    }

    @Test
    void clockOutComputesTotalsAndOvertimeSplit() {
        // 01:00-10:00 UTC = 540 minutes; default 30m break => 510 total => 480 regular + 30 overtime
        Instant in = TODAY.atTime(1, 0).toInstant(ZoneOffset.UTC);
        Attendance session = openSession(in);
        when(attendanceRepository.findOpenSessionForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(session));
        when(attendanceRepository.findByEmployeeIdAndWorkDateOrderByClockInAt(eq(EMPLOYEE_ID), any()))
                .thenReturn(List.of(session));

        Attendance result = service.clockOut(EMPLOYEE_ID, null); // default break 30

        assertThat(result.getStatus()).isEqualTo(AttendanceStatus.COMPLETED);
        assertThat(result.getTotalWorkedMinutes()).isEqualTo(540 - 30);
        assertThat(result.getRegularMinutes()).isEqualTo(480);
        assertThat(result.getOvertimeMinutes()).isEqualTo(30);
        verify(auditService).record(eq(EMPLOYEE_ID), eq("CLOCK_OUT"), eq("ATTENDANCE"), any(),
                eq("OPEN"), eq("COMPLETED"), any());
    }

    @Test
    void overtimeThresholdAppliesToWholeDayChronologicallyNotPerSession() {
        // Existing completed morning session of 300 minutes; evening session of 240 closes now.
        Instant morningIn = TODAY.atTime(9, 0).toInstant(ZoneOffset.UTC);
        Attendance morning = completed(morningIn, 0, 300);
        morning.setRegularMinutes(300);
        morning.setOvertimeMinutes(0);

        Instant eveningIn = NOW.minusSeconds(240 * 60L);
        Attendance evening = openSession(eveningIn);

        when(attendanceRepository.findOpenSessionForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(evening));
        when(attendanceRepository.findByEmployeeIdAndWorkDateOrderByClockInAt(eq(EMPLOYEE_ID), any()))
                .thenReturn(List.of(morning, evening));

        service.clockOut(EMPLOYEE_ID, 0);

        // Day total 540 > threshold 480: morning keeps 300 regular,
        // evening gets only the remaining 180 regular + 60 overtime.
        assertThat(morning.getRegularMinutes()).isEqualTo(300);
        assertThat(morning.getOvertimeMinutes()).isEqualTo(0);
        assertThat(evening.getTotalWorkedMinutes()).isEqualTo(240);
        assertThat(evening.getRegularMinutes()).isEqualTo(180);
        assertThat(evening.getOvertimeMinutes()).isEqualTo(60);
    }

    @Test
    void overnightSessionBelongsToStartDateAndComputesAcrossMidnight() {
        // Clock fixed at 02:00 the next day; the session started 22:00 yesterday.
        Clock nightClock = Clock.fixed(Instant.parse("2026-12-24T02:00:00Z"), ZoneOffset.UTC);
        AttendanceService nightService =
                new AttendanceService(attendanceRepository, employeeRepository, auditService, nightClock);

        Instant in = Instant.parse("2026-12-23T22:00:00Z");
        Attendance session = openSession(in); // workDate 2026-12-23
        when(attendanceRepository.findOpenSessionForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(session));
        when(attendanceRepository.findByEmployeeIdAndWorkDateOrderByClockInAt(eq(EMPLOYEE_ID), any()))
                .thenReturn(List.of(session));

        Attendance result = nightService.clockOut(EMPLOYEE_ID, 0);

        assertThat(result.getWorkDate()).isEqualTo(LocalDate.of(2026, 12, 23));
        assertThat(result.getTotalWorkedMinutes()).isEqualTo(240); // 4 hours across midnight
        assertThat(result.getRegularMinutes()).isEqualTo(240);
        assertThat(result.getOvertimeMinutes()).isEqualTo(0);
    }

    @Test
    void explicitBreakOverridesPolicyDefault() {
        Instant in = NOW.minusSeconds(480 * 60L);
        Attendance session = openSession(in);
        when(attendanceRepository.findOpenSessionForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(session));
        when(attendanceRepository.findByEmployeeIdAndWorkDateOrderByClockInAt(eq(EMPLOYEE_ID), any()))
                .thenReturn(List.of(session));

        Attendance result = service.clockOut(EMPLOYEE_ID, 60);

        assertThat(result.getUnpaidBreakMinutes()).isEqualTo(60);
        assertThat(result.getTotalWorkedMinutes()).isEqualTo(480 - 60);
    }

    @Test
    void fallsBackToDefaultsWhenNoPolicyAssigned() {
        when(employee.getWorkPolicy()).thenReturn(null);
        assertThat(service.zoneOf(employee)).isEqualTo(ZoneId.of("UTC"));
        assertThat(service.todayFor(employee)).isEqualTo(TODAY);
    }
}
