package com.workledger.reporting;

import com.workledger.common.util.CsvUtils;
import com.workledger.department.DepartmentRepository;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import com.workledger.leave.LeaveRequestRepository;
import com.workledger.reporting.dto.DepartmentReportRow;
import com.workledger.reporting.dto.MonthlyReportRow;
import com.workledger.timesheet.Timesheet;
import com.workledger.timesheet.TimesheetEntryRepository;
import com.workledger.timesheet.TimesheetRepository;
import com.workledger.timesheet.TimesheetStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Administrator reporting. All aggregations run in the database; payroll-ready
 * figures come from approved timesheet entries stored per work date, so weeks
 * spanning a month boundary contribute only their in-month days. WorkLedger
 * does not calculate legally compliant payroll, taxation, or salary deductions.
 */
@Service
public class ReportService {

    private final TimesheetEntryRepository entryRepository;
    private final TimesheetRepository timesheetRepository;
    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final LeaveRequestRepository leaveRequestRepository;

    public ReportService(TimesheetEntryRepository entryRepository,
                         TimesheetRepository timesheetRepository,
                         EmployeeRepository employeeRepository,
                         DepartmentRepository departmentRepository,
                         LeaveRequestRepository leaveRequestRepository) {
        this.entryRepository = entryRepository;
        this.timesheetRepository = timesheetRepository;
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.leaveRequestRepository = leaveRequestRepository;
    }

    @Transactional(readOnly = true)
    public List<MonthlyReportRow> monthlyReport(int year, int month, Long departmentId, Long employeeId) {
        List<Object[]> raw = departmentId != null
                ? entryRepository.approvedMonthlyTotalsByDepartment(departmentId, year, month)
                : entryRepository.approvedMonthlyTotals(year, month);

        Map<Long, long[]> totalsByEmployee = new HashMap<>();
        for (Object[] row : raw) {
            totalsByEmployee.put((Long) row[0],
                    new long[]{toLong(row[1]), toLong(row[2]), toLong(row[3])});
        }
        if (totalsByEmployee.isEmpty()) {
            return List.of();
        }

        List<Employee> employees = employeeRepository.findDetailedByIds(totalsByEmployee.keySet());
        List<MonthlyReportRow> rows = new ArrayList<>();
        for (Employee employee : employees) {
            if (employeeId != null && !employee.getId().equals(employeeId)) {
                continue;
            }
            long[] totals = totalsByEmployee.get(employee.getId());
            rows.add(new MonthlyReportRow(
                    employee.getId(),
                    employee.getEmployeeCode(),
                    employee.getFullName(),
                    employee.getDepartment() != null ? employee.getDepartment().getName() : "Unassigned",
                    totals[0], totals[1], totals[2]));
        }
        rows.sort((a, b) -> a.employeeName().compareToIgnoreCase(b.employeeName()));
        return rows;
    }

    @Transactional(readOnly = true)
    public List<DepartmentReportRow> departmentReport(int year, int month) {
        List<Object[]> raw = entryRepository.approvedMonthlyTotals(year, month);
        if (raw.isEmpty()) {
            return List.of();
        }
        List<Employee> employees = employeeRepository.findDetailedByIds(
                raw.stream().map(r -> (Long) r[0]).collect(Collectors.toSet()));

        Map<Long, long[]> byDepartment = new HashMap<>();
        Map<Long, Long> employeeCount = new HashMap<>();
        for (Employee employee : employees) {
            Long deptId = employee.getDepartment() != null ? employee.getDepartment().getId() : null;
            long[] totals = byDepartment.computeIfAbsent(deptId, k -> new long[3]);
            long[] empTotals = totalsFor(raw, employee.getId());
            totals[0] += empTotals[0];
            totals[1] += empTotals[1];
            totals[2] += empTotals[2];
            employeeCount.merge(deptId, 1L, Long::sum);
        }

        Map<Long, String> names = new HashMap<>();
        departmentRepository.findAll().forEach(d -> names.put(d.getId(), d.getName()));

        List<DepartmentReportRow> rows = new ArrayList<>();
        for (var entry : byDepartment.entrySet()) {
            rows.add(new DepartmentReportRow(
                    entry.getKey(),
                    entry.getKey() == null ? "Unassigned" : names.getOrDefault(entry.getKey(), "Unknown"),
                    employeeCount.getOrDefault(entry.getKey(), 0L),
                    entry.getValue()[0], entry.getValue()[1], entry.getValue()[2]));
        }
        rows.sort((a, b) -> a.departmentName().compareToIgnoreCase(b.departmentName()));
        return rows;
    }

    @Transactional(readOnly = true)
    public Page<Timesheet> timesheetSummary(TimesheetStatus status, Pageable pageable) {
        return timesheetRepository.findByStatusWithEmployee(status, pageable);
    }

    @Transactional(readOnly = true)
    public Map<String, Long> leaveUtilization(int year) {
        Map<String, Long> utilization = new HashMap<>();
        for (Object[] row : leaveRequestRepository.approvedDaysByTypeForYear(year)) {
            utilization.put(row[0].toString(), toLong(row[1]));
        }
        return utilization;
    }

    public String monthlyCsv(int year, int month, Long departmentId, Long employeeId) {
        List<MonthlyReportRow> rows = monthlyReport(year, month, departmentId, employeeId);
        StringBuilder csv = new StringBuilder();
        csv.append(CsvUtils.row("Employee Code", "Employee", "Department",
                "Total Minutes", "Regular Minutes", "Overtime Minutes")).append("\n");
        for (MonthlyReportRow row : rows) {
            csv.append(CsvUtils.row(
                    row.employeeCode(),
                    row.employeeName(),
                    row.departmentName(),
                    String.valueOf(row.totalWorkedMinutes()),
                    String.valueOf(row.regularMinutes()),
                    String.valueOf(row.overtimeMinutes()))).append("\n");
        }
        return csv.toString();
    }

    private long[] totalsFor(List<Object[]> raw, Long employeeId) {
        for (Object[] row : raw) {
            if (row[0].equals(employeeId)) {
                return new long[]{toLong(row[1]), toLong(row[2]), toLong(row[3])};
            }
        }
        return new long[3];
    }

    private long toLong(Object value) {
        return value instanceof Number number ? number.longValue() : 0L;
    }
}
