package com.workledger.timesheet;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface TimesheetEntryRepository extends JpaRepository<TimesheetEntry, Long> {

    /**
     * Payroll-ready aggregation: approved timesheet entries grouped by employee
     * for a calendar month. Because entries are stored per work date, weeks that
     * span a month boundary contribute only the days falling inside the month.
     */
    @Query("""
            SELECT e.timesheet.employee.id, SUM(e.totalWorkedMinutes), SUM(e.regularMinutes), SUM(e.overtimeMinutes)
            FROM TimesheetEntry e
            WHERE e.timesheet.status = com.workledger.timesheet.TimesheetStatus.APPROVED
              AND year(e.workDate) = :year
              AND month(e.workDate) = :month
            GROUP BY e.timesheet.employee.id
            """)
    List<Object[]> approvedMonthlyTotals(@Param("year") int year, @Param("month") int month);

    @Query("""
            SELECT e.timesheet.employee.id, SUM(e.totalWorkedMinutes), SUM(e.regularMinutes), SUM(e.overtimeMinutes)
            FROM TimesheetEntry e
            WHERE e.timesheet.status = com.workledger.timesheet.TimesheetStatus.APPROVED
              AND e.timesheet.employee.department.id = :departmentId
              AND year(e.workDate) = :year
              AND month(e.workDate) = :month
            GROUP BY e.timesheet.employee.id
            """)
    List<Object[]> approvedMonthlyTotalsByDepartment(@Param("departmentId") Long departmentId,
                                                     @Param("year") int year,
                                                     @Param("month") int month);
}
