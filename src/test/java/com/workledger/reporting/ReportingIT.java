package com.workledger.reporting;

import com.workledger.department.Department;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRole;
import com.workledger.policy.WorkPolicy;
import com.workledger.reporting.dto.MonthlyReportRow;
import com.workledger.support.BaseIntegrationTest;
import com.workledger.timesheet.Timesheet;
import com.workledger.timesheet.TimesheetEntry;
import com.workledger.timesheet.TimesheetRepository;
import com.workledger.timesheet.TimesheetStatus;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Report aggregations validated against a known dataset, including a timesheet
 * week that crosses a month boundary: because entries are snapshotted per work
 * date, only the in-month days may count toward each month.
 */
class ReportingIT extends BaseIntegrationTest {

    @Autowired
    private ReportService reportService;
    @Autowired
    private TimesheetRepository timesheetRepository;

    private Employee seedApprovedSheet(String firstName, int[][] entries) {
        Department dept = newDepartment("Finance-" + firstName);
        WorkPolicy policy = newPolicy("UTC");
        Employee manager = newEmployee("Lena" + firstName, EmployeeRole.MANAGER, dept, null, policy);
        Employee employee = newEmployee(firstName, EmployeeRole.EMPLOYEE, dept, manager, policy);

        // Week of Monday 2026-11-30 to Sunday 2026-12-06 crosses the Nov/Dec boundary.
        Timesheet sheet = new Timesheet();
        sheet.setEmployee(employee);
        sheet.setWeekStartDate(LocalDate.of(2026, 11, 30));
        sheet.setWeekEndDate(LocalDate.of(2026, 12, 6));
        sheet.setStatus(TimesheetStatus.APPROVED);
        sheet.setSubmittedAt(Instant.now());
        sheet.setReviewedAt(Instant.now());
        sheet.setReviewedBy(manager);
        int total = 0, regular = 0, overtime = 0;
        for (int[] e : entries) {
            TimesheetEntry entry = new TimesheetEntry();
            entry.setWorkDate(LocalDate.of(2026, e[0], e[1]));
            entry.setTotalWorkedMinutes(e[2]);
            entry.setRegularMinutes(e[3]);
            entry.setOvertimeMinutes(e[4]);
            sheet.addEntry(entry);
            total += e[2];
            regular += e[3];
            overtime += e[4];
        }
        sheet.setTotalWorkedMinutes(total);
        sheet.setRegularMinutes(regular);
        sheet.setOvertimeMinutes(overtime);
        timesheetRepository.save(sheet);
        return employee;
    }

    @Test
    void monthCrossingWeekCountsOnlyInMonthDays() {
        // Nov 30: 480 regular; Dec 1: 480 regular; Dec 2: 540 = 480 regular + 60 overtime.
        Employee emp = seedApprovedSheet("Priya", new int[][]{
                {11, 30, 480, 480, 0},
                {12, 1, 480, 480, 0},
                {12, 2, 540, 480, 60}});

        List<MonthlyReportRow> december = reportService.monthlyReport(2026, 12, null, null);
        assertThat(december).hasSize(1);
        MonthlyReportRow row = december.get(0);
        assertThat(row.employeeId()).isEqualTo(emp.getId());
        assertThat(row.totalWorkedMinutes()).isEqualTo(1020); // 480 + 540, excludes Nov 30
        assertThat(row.regularMinutes()).isEqualTo(960);
        assertThat(row.overtimeMinutes()).isEqualTo(60);

        List<MonthlyReportRow> november = reportService.monthlyReport(2026, 11, null, null);
        assertThat(november).hasSize(1);
        assertThat(november.get(0).totalWorkedMinutes()).isEqualTo(480);
        assertThat(november.get(0).overtimeMinutes()).isZero();
    }

    @Test
    void draftAndSubmittedTimesheetsAreExcluded() {
        Employee emp = seedApprovedSheet("Daniel", new int[][]{{12, 1, 480, 480, 0}});

        Timesheet draft = new Timesheet();
        draft.setEmployee(emp);
        draft.setWeekStartDate(LocalDate.of(2026, 12, 7));
        draft.setWeekEndDate(LocalDate.of(2026, 12, 13));
        draft.setStatus(TimesheetStatus.SUBMITTED);
        TimesheetEntry entry = new TimesheetEntry();
        entry.setWorkDate(LocalDate.of(2026, 12, 7));
        entry.setTotalWorkedMinutes(480);
        entry.setRegularMinutes(480);
        entry.setOvertimeMinutes(0);
        draft.addEntry(entry);
        draft.setTotalWorkedMinutes(480);
        draft.setRegularMinutes(480);
        draft.setOvertimeMinutes(0);
        timesheetRepository.save(draft);

        List<MonthlyReportRow> december = reportService.monthlyReport(2026, 12, null, null);
        assertThat(december).hasSize(1);
        assertThat(december.get(0).totalWorkedMinutes()).isEqualTo(480); // only approved
    }

    @Test
    void csvExportEscapesFormulaInjection() {
        // Employee whose name begins with '=' would otherwise execute as a spreadsheet formula.
        seedApprovedSheet("=cmd|'/c calc'!A1", new int[][]{{12, 1, 480, 480, 0}});

        String csv = reportService.monthlyCsv(2026, 12, null, null);

        assertThat(csv).contains("Employee Code,Employee,Department");
        assertThat(csv).contains("'=cmd|"); // neutralized with a leading apostrophe
        assertThat(csv.lines().count()).isEqualTo(2);
    }

    @Test
    void departmentFilterNarrowsResults() {
        seedApprovedSheet("Marta", new int[][]{{12, 1, 480, 480, 0}});
        Employee other = seedApprovedSheet("Omar", new int[][]{{12, 1, 300, 300, 0}});

        Long deptId = other.getDepartment().getId();
        List<MonthlyReportRow> filtered = reportService.monthlyReport(2026, 12, deptId, null);
        assertThat(filtered).hasSize(1);
        assertThat(filtered.get(0).employeeId()).isEqualTo(other.getId());
        assertThat(filtered.get(0).totalWorkedMinutes()).isEqualTo(300);
    }
}
