package com.workledger.schema;

import com.workledger.department.Department;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRole;
import com.workledger.policy.WorkPolicy;
import com.workledger.support.BaseIntegrationTest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Database-level guarantees: check constraints and unique indexes must hold even bypassing JPA. */
class SchemaConstraintsIT extends BaseIntegrationTest {

    private Employee newStaff() {
        Department dept = newDepartment("Engineering");
        WorkPolicy policy = newPolicy("UTC");
        return newEmployee("Priya", EmployeeRole.EMPLOYEE, dept, null, policy);
    }

    private void insertTimesheet(Long employeeId, String weekStart, String weekEnd) {
        jdbc.update("INSERT INTO timesheets (employee_id, week_start_date, week_end_date, status,"
                        + " total_worked_minutes, regular_minutes, overtime_minutes, version)"
                        + " VALUES (?, ?, ?, 'DRAFT', 0, 0, 0, 0)",
                employeeId, java.sql.Date.valueOf(weekStart), java.sql.Date.valueOf(weekEnd));
    }

    @Test
    void timesheetWeekMustBeExactlySevenDays() {
        Employee emp = newStaff();
        assertThatThrownBy(() -> insertTimesheet(emp.getId(), "2026-12-21", "2026-12-26"))
                .hasMessageContaining("chk_timesheet_week_length");
    }

    @Test
    void timesheetWeekMustStartOnMonday() {
        Employee emp = newStaff();
        assertThatThrownBy(() -> insertTimesheet(emp.getId(), "2026-12-22", "2026-12-28"))
                .hasMessageContaining("chk_timesheet_week_monday");
    }

    @Test
    void oneTimesheetPerEmployeePerWeek() {
        Employee emp = newStaff();
        insertTimesheet(emp.getId(), "2026-12-21", "2026-12-27");
        assertThatThrownBy(() -> insertTimesheet(emp.getId(), "2026-12-21", "2026-12-27"))
                .hasMessageContaining("uq_timesheet_employee_week");
    }

    @Test
    void clockOutMustFollowClockIn() {
        Employee emp = newStaff();
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO attendance (employee_id, clock_in_at, clock_out_at, work_date,"
                        + " unpaid_break_minutes, total_worked_minutes, regular_minutes,"
                        + " overtime_minutes, status, version)"
                        + " VALUES (?, now(), now() - interval '1 hour', CURRENT_DATE, 0, 0, 0, 0, 'COMPLETED', 0)",
                emp.getId()))
                .hasMessageContaining("chk_clockout_after_clockin");
    }

    @Test
    void breakCannotExceedSessionDuration() {
        Employee emp = newStaff();
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO attendance (employee_id, clock_in_at, clock_out_at, work_date,"
                        + " unpaid_break_minutes, total_worked_minutes, regular_minutes,"
                        + " overtime_minutes, status, version)"
                        + " VALUES (?, now() - interval '1 hour', now(), CURRENT_DATE, 90, 0, 0, 0, 'COMPLETED', 0)",
                emp.getId()))
                .hasMessageContaining("chk_break_within_session");
    }

    @Test
    void usedDaysCannotExceedTotalDays() {
        Employee emp = newStaff();
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO leave_balances (employee_id, leave_type, balance_year, total_days, used_days)"
                        + " VALUES (?, 'ANNUAL', 2026, 10, 11)",
                emp.getId()))
                .hasMessageContaining("chk_used_within_total");
    }

    @Test
    void oneBalanceRowPerEmployeeTypeYear() {
        Employee emp = newStaff();
        jdbc.update("INSERT INTO leave_balances (employee_id, leave_type, balance_year, total_days, used_days)"
                + " VALUES (?, 'ANNUAL', 2026, 20, 0)", emp.getId());
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO leave_balances (employee_id, leave_type, balance_year, total_days, used_days)"
                        + " VALUES (?, 'ANNUAL', 2026, 25, 0)",
                emp.getId()))
                .hasMessageContaining("uq_balance_employee_type_year");
    }

    @Test
    void employeeCannotBeOwnManager() {
        Employee emp = newStaff();
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE employees SET manager_id = id WHERE id = ?", emp.getId()))
                .hasMessageContaining("chk_employee_not_own_manager");
    }

    @Test
    void employeeCodeAndEmailAreUnique() {
        Employee emp = newStaff();
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO employees (employee_code, first_name, last_name, email, password_hash,"
                        + " role, joining_date, active) VALUES (?, 'X', 'Y', 'other@x.test', 'x',"
                        + " 'EMPLOYEE', CURRENT_DATE, true)",
                emp.getEmployeeCode()))
                .hasMessageContaining("employee_code");
        assertThatThrownBy(() -> jdbc.update(
                "INSERT INTO employees (employee_code, first_name, last_name, email, password_hash,"
                        + " role, joining_date, active) VALUES ('TST-UNIQ-9', 'X', 'Y', ?, 'x',"
                        + " 'EMPLOYEE', CURRENT_DATE, true)",
                emp.getEmail()))
                .hasMessageContaining("email");
    }

    @Test
    void attendanceCheckConstraintNamesExistInSchema() {
        // Documents the expected constraint inventory; guards against accidental drops in migrations.
        var names = jdbc.queryForList(
                "SELECT conname FROM pg_constraint WHERE conname LIKE 'chk_%' OR conname LIKE 'uq_%'",
                String.class);
        org.assertj.core.api.Assertions.assertThat(names).contains(
                "chk_timesheet_week_length",
                "chk_timesheet_week_monday",
                "chk_clockout_after_clockin",
                "chk_break_within_session",
                "chk_used_within_total",
                "chk_employee_not_own_manager");
    }
}
