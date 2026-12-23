package com.workledger.timesheet;

import com.workledger.attendance.AttendanceService;
import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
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
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TimesheetServiceTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 21);
    private static final Long SHEET_ID = 55L;
    private static final Long OWNER_ID = 10L;
    private static final Long MANAGER_ID = 20L;
    private static final Long OTHER_MANAGER_ID = 30L;

    @Mock
    private TimesheetRepository timesheetRepository;
    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private AttendanceService attendanceService;
    @Mock
    private AuditService auditService;

    private final Clock clock = Clock.fixed(Instant.parse("2026-12-28T09:00:00Z"), ZoneOffset.UTC);

    private TimesheetService service;
    private Employee owner;
    private Employee manager;

    @BeforeEach
    void setUp() {
        service = new TimesheetService(timesheetRepository, employeeRepository,
                attendanceService, auditService, clock);

        manager = mock(Employee.class);
        lenient().when(manager.getId()).thenReturn(MANAGER_ID);

        owner = mock(Employee.class);
        lenient().when(owner.getId()).thenReturn(OWNER_ID);
        lenient().when(owner.getManager()).thenReturn(manager);

        lenient().when(employeeRepository.findById(anyLong())).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            return Optional.of(id.equals(OWNER_ID) ? owner : manager);
        });
        lenient().when(timesheetRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private Timesheet sheet(TimesheetStatus status) {
        Timesheet t = new Timesheet();
        t.setEmployee(owner);
        t.setWeekStartDate(MONDAY);
        t.setWeekEndDate(MONDAY.plusDays(6));
        t.setStatus(status);
        TimesheetEntry entry = new TimesheetEntry();
        entry.setWorkDate(MONDAY);
        entry.setTotalWorkedMinutes(480);
        entry.setRegularMinutes(480);
        entry.setOvertimeMinutes(0);
        t.addEntry(entry);
        t.setTotalWorkedMinutes(480);
        t.setRegularMinutes(480);
        t.setOvertimeMinutes(0);
        return t;
    }

    private void stubOwned(Timesheet t) {
        when(timesheetRepository.findById(SHEET_ID)).thenReturn(Optional.of(t));
        // Entity ids are null in unit tests, so detailed() reloads match by any id.
        lenient().when(timesheetRepository.findDetailedById(any())).thenReturn(Optional.of(t));
    }

    private void stubLocked(Timesheet t) {
        when(timesheetRepository.findByIdForUpdate(SHEET_ID)).thenReturn(Optional.of(t));
        lenient().when(timesheetRepository.findDetailedById(any())).thenReturn(Optional.of(t));
    }

    @Test
    void generateRequiresMondayStart() {
        assertThatThrownBy(() -> service.generate(OWNER_ID, LocalDate.of(2026, 12, 22)))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Monday");
    }

    @Test
    void generateRejectsDuplicateWeek() {
        when(timesheetRepository.existsByEmployeeIdAndWeekStartDate(OWNER_ID, MONDAY)).thenReturn(true);
        assertThatThrownBy(() -> service.generate(OWNER_ID, MONDAY))
                .isInstanceOf(DuplicateResourceException.class);
    }

    @Test
    void submitRequiresDraftStatus() {
        Timesheet t = sheet(TimesheetStatus.SUBMITTED);
        stubOwned(t);
        assertThatThrownBy(() -> service.submit(SHEET_ID, OWNER_ID))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void submitBlockedByOpenAttendanceInWeek() {
        Timesheet t = sheet(TimesheetStatus.DRAFT);
        stubOwned(t);
        when(attendanceService.hasOpenSessionInRange(OWNER_ID, MONDAY, MONDAY.plusDays(6))).thenReturn(true);
        assertThatThrownBy(() -> service.submit(SHEET_ID, OWNER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("Incomplete attendance");
    }

    @Test
    void submitBlockedWhenNoEntries() {
        Timesheet t = sheet(TimesheetStatus.DRAFT);
        t.clearEntries();
        stubOwned(t);
        assertThatThrownBy(() -> service.submit(SHEET_ID, OWNER_ID))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("no attendance entries");
    }

    @Test
    void submitTransitionsDraftToSubmitted() {
        Timesheet t = sheet(TimesheetStatus.DRAFT);
        stubOwned(t);
        Timesheet result = service.submit(SHEET_ID, OWNER_ID);
        assertThat(result.getStatus()).isEqualTo(TimesheetStatus.SUBMITTED);
        assertThat(result.getSubmittedAt()).isEqualTo(clock.instant());
        verify(auditService).record(eq(OWNER_ID), eq("TIMESHEET_SUBMITTED"), eq("TIMESHEET"),
                any(), eq("DRAFT"), eq("SUBMITTED"), any());
    }

    @Test
    void employeeCannotModifyAnotherEmployeesTimesheet() {
        Timesheet t = sheet(TimesheetStatus.DRAFT);
        stubOwned(t);
        assertThatThrownBy(() -> service.submit(SHEET_ID, 999L))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    void approveRequiresSubmittedStatus() {
        Timesheet t = sheet(TimesheetStatus.DRAFT);
        stubLocked(t);
        assertThatThrownBy(() -> service.approve(SHEET_ID, MANAGER_ID))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void managerCannotApproveOwnTimesheet() {
        // Timesheet owned by the manager themselves
        Employee selfManaged = mock(Employee.class);
        when(selfManaged.getId()).thenReturn(MANAGER_ID);
        Timesheet t = sheet(TimesheetStatus.SUBMITTED);
        t.setEmployee(selfManaged);
        stubLocked(t);
        assertThatThrownBy(() -> service.approve(SHEET_ID, MANAGER_ID))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("own timesheet");
    }

    @Test
    void unrelatedManagerCannotApprove() {
        Timesheet t = sheet(TimesheetStatus.SUBMITTED);
        stubLocked(t);
        assertThatThrownBy(() -> service.approve(SHEET_ID, OTHER_MANAGER_ID))
                .isInstanceOf(AccessDeniedException.class)
                .hasMessageContaining("assigned manager");
    }

    @Test
    void approveTransitionsAndStampsReview() {
        Timesheet t = sheet(TimesheetStatus.SUBMITTED);
        stubLocked(t);
        Timesheet result = service.approve(SHEET_ID, MANAGER_ID);
        assertThat(result.getStatus()).isEqualTo(TimesheetStatus.APPROVED);
        assertThat(result.getReviewedBy().getId()).isEqualTo(MANAGER_ID);
        assertThat(result.getReviewedAt()).isEqualTo(clock.instant());
        verify(auditService).record(eq(MANAGER_ID), eq("TIMESHEET_APPROVED"), eq("TIMESHEET"),
                any(), eq("SUBMITTED"), eq("APPROVED"), any());
    }

    @Test
    void rejectRequiresReason() {
        assertThatThrownBy(() -> service.reject(SHEET_ID, MANAGER_ID, "  "))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("reason");
    }

    @Test
    void rejectTransitionsWithTrimmedReason() {
        Timesheet t = sheet(TimesheetStatus.SUBMITTED);
        stubLocked(t);
        Timesheet result = service.reject(SHEET_ID, MANAGER_ID, " Hours look wrong ");
        assertThat(result.getStatus()).isEqualTo(TimesheetStatus.REJECTED);
        assertThat(result.getRejectionReason()).isEqualTo("Hours look wrong");
    }

    @Test
    void reviseOnlyAllowedFromRejected() {
        Timesheet t = sheet(TimesheetStatus.APPROVED);
        stubOwned(t);
        assertThatThrownBy(() -> service.revise(SHEET_ID, OWNER_ID))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void reviseReturnsToDraftAndClearsReviewMetadata() {
        Timesheet t = sheet(TimesheetStatus.REJECTED);
        t.setReviewedBy(manager);
        t.setRejectionReason("bad");
        stubOwned(t);
        Timesheet result = service.revise(SHEET_ID, OWNER_ID);
        assertThat(result.getStatus()).isEqualTo(TimesheetStatus.DRAFT);
        assertThat(result.getReviewedBy()).isNull();
        assertThat(result.getRejectionReason()).isNull();
        assertThat(result.getSubmittedAt()).isNull();
    }
}
