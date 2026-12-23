package com.workledger.config;

import com.workledger.attendance.Attendance;
import com.workledger.attendance.AttendanceRepository;
import com.workledger.attendance.AttendanceStatus;
import com.workledger.audit.AuditLog;
import com.workledger.audit.AuditLogRepository;
import com.workledger.department.Department;
import com.workledger.department.DepartmentRepository;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import com.workledger.employee.EmployeeRole;
import com.workledger.leave.LeaveBalance;
import com.workledger.leave.LeaveBalanceRepository;
import com.workledger.leave.LeaveRequest;
import com.workledger.leave.LeaveRequestRepository;
import com.workledger.leave.LeaveStatus;
import com.workledger.leave.LeaveType;
import com.workledger.policy.WorkPolicy;
import com.workledger.policy.WorkPolicyRepository;
import com.workledger.timesheet.Timesheet;
import com.workledger.timesheet.TimesheetEntry;
import com.workledger.timesheet.TimesheetRepository;
import com.workledger.timesheet.TimesheetStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.List;

/**
 * Development-only synthetic demo data. Disabled in production
 * (application-prod.yml forces workledger.demo-data.enabled=false).
 * Passwords arrive through environment variables and are BCrypt-hashed
 * before insertion. Never seed real user data here.
 */
@Component
@ConditionalOnProperty(name = "workledger.demo-data.enabled", havingValue = "true")
public class DemoDataInitializer implements CommandLineRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataInitializer.class);

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final WorkPolicyRepository workPolicyRepository;
    private final AttendanceRepository attendanceRepository;
    private final TimesheetRepository timesheetRepository;
    private final LeaveBalanceRepository leaveBalanceRepository;
    private final LeaveRequestRepository leaveRequestRepository;
    private final AuditLogRepository auditLogRepository;
    private final PasswordEncoder passwordEncoder;

    @Value("${workledger.demo-data.admin-password:AdminPassw0rd!}")
    private String adminPassword;
    @Value("${workledger.demo-data.manager-password:ManagerPassw0rd!}")
    private String managerPassword;
    @Value("${workledger.demo-data.employee-password:EmployeePassw0rd!}")
    private String employeePassword;

    public DemoDataInitializer(EmployeeRepository employeeRepository,
                               DepartmentRepository departmentRepository,
                               WorkPolicyRepository workPolicyRepository,
                               AttendanceRepository attendanceRepository,
                               TimesheetRepository timesheetRepository,
                               LeaveBalanceRepository leaveBalanceRepository,
                               LeaveRequestRepository leaveRequestRepository,
                               AuditLogRepository auditLogRepository,
                               PasswordEncoder passwordEncoder) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.workPolicyRepository = workPolicyRepository;
        this.attendanceRepository = attendanceRepository;
        this.timesheetRepository = timesheetRepository;
        this.leaveBalanceRepository = leaveBalanceRepository;
        this.leaveRequestRepository = leaveRequestRepository;
        this.auditLogRepository = auditLogRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (employeeRepository.count() > 0) {
            log.info("Demo data already present; skipping initialization");
            return;
        }
        log.info("Initializing synthetic demo data (development only)");

        Department engineering = departmentRepository.save(dept("Engineering", "Product and platform engineering"));
        Department hr = departmentRepository.save(dept("Human Resources", "People operations"));
        Department finance = departmentRepository.save(dept("Finance", "Accounting and planning"));
        Department operations = departmentRepository.save(dept("Operations", "Business operations"));

        WorkPolicy india = workPolicyRepository.save(policy("Standard India", "Asia/Kolkata", 480, 480, 5, 30));
        WorkPolicy us = workPolicyRepository.save(policy("Standard US East", "America/New_York", 480, 480, 5, 30));
        workPolicyRepository.save(policy("Flexible EU", "Europe/Berlin", 420, 420, 5, 30));

        Employee admin = saveEmployee("ADM-0001", "Asha", "Raman", "admin@workledger.demo",
                adminPassword, null, finance, null, EmployeeRole.ADMIN, "System Administrator");

        Employee manager1 = saveEmployee("MGR-1001", "Vikram", "Shah", "vikram.shah@workledger.demo",
                managerPassword, india, engineering, null, EmployeeRole.MANAGER, "Engineering Manager");
        Employee manager2 = saveEmployee("MGR-1002", "Lena", "Kovacs", "lena.kovacs@workledger.demo",
                managerPassword, us, operations, null, EmployeeRole.MANAGER, "Operations Manager");

        Employee e1 = saveEmployee("EMP-2001", "Priya", "Nair", "priya.nair@workledger.demo",
                employeePassword, india, engineering, manager1, EmployeeRole.EMPLOYEE, "Software Engineer");
        Employee e2 = saveEmployee("EMP-2002", "Daniel", "Okafor", "daniel.okafor@workledger.demo",
                employeePassword, india, engineering, manager1, EmployeeRole.EMPLOYEE, "QA Engineer");
        Employee e3 = saveEmployee("EMP-2003", "Marta", "Silva", "marta.silva@workledger.demo",
                employeePassword, india, engineering, manager1, EmployeeRole.EMPLOYEE, "DevOps Engineer");
        Employee e4 = saveEmployee("EMP-2004", "Chen", "Wei", "chen.wei@workledger.demo",
                employeePassword, india, engineering, manager1, EmployeeRole.EMPLOYEE, "Software Engineer");
        Employee e5 = saveEmployee("EMP-2005", "Sofia", "Petrova", "sofia.petrova@workledger.demo",
                employeePassword, us, operations, manager2, EmployeeRole.EMPLOYEE, "Operations Analyst");
        Employee e6 = saveEmployee("EMP-2006", "Arun", "Mehta", "arun.mehta@workledger.demo",
                employeePassword, us, finance, manager2, EmployeeRole.EMPLOYEE, "Financial Analyst");
        Employee e7 = saveEmployee("EMP-2007", "Grace", "Muller", "grace.muller@workledger.demo",
                employeePassword, us, hr, manager2, EmployeeRole.EMPLOYEE, "HR Specialist");
        Employee e8 = saveEmployee("EMP-2008", "Omar", "Haddad", "omar.haddad@workledger.demo",
                employeePassword, us, operations, manager2, EmployeeRole.EMPLOYEE, "Support Lead");

        List<Employee> staff = List.of(e1, e2, e3, e4, e5, e6, e7, e8);

        int year = LocalDate.now().getYear();
        for (Employee emp : staff) {
            saveBalance(emp, LeaveType.ANNUAL, year, 20);
            saveBalance(emp, LeaveType.SICK, year, 10);
        }

        seedAttendance(staff);
        seedTimesheets(staff, manager1, manager2);
        seedLeaveRequests(e1, e5, manager1, manager2);
        seedAuditTrail(admin, staff);

        log.info("Demo data created: 1 admin, 2 managers, 8 employees across 4 departments");
        log.info("Demo logins -> admin@workledger.demo / vikram.shah@workledger.demo / priya.nair@workledger.demo");
    }

    /** A small audit trail so administrators can see the audit log screen populated. */
    private void seedAuditTrail(Employee admin, List<Employee> staff) {
        for (Employee emp : staff) {
            audit(admin.getId(), "EMPLOYEE_CREATED", "Employee", emp.getId(), null, null,
                    "Demo account provisioned for " + emp.getEmployeeCode());
        }
        audit(admin.getId(), "LEAVE_BALANCE_UPDATED", "LeaveBalance", null, null, null,
                "Initial ANNUAL/SICK balances assigned for the current year");
        audit(staff.get(0).getId(), "LEAVE_REQUESTED", "LeaveRequest", null, null, "PENDING",
                "ANNUAL leave requested for 3 working days");
    }

    private void audit(Long actorId, String action, String entityType, Long entityId,
                       String previousStatus, String newStatus, String metadata) {
        AuditLog entry = new AuditLog();
        entry.setActorEmployeeId(actorId);
        entry.setAction(action);
        entry.setEntityType(entityType);
        entry.setEntityId(entityId);
        entry.setPreviousStatus(previousStatus);
        entry.setNewStatus(newStatus);
        entry.setMetadata(metadata);
        auditLogRepository.save(entry);
    }

    private Department dept(String name, String description) {
        Department d = new Department();
        d.setName(name);
        d.setDescription(description);
        return d;
    }

    private WorkPolicy policy(String name, String timezone, int daily, int overtimeThreshold,
                              int weeklyDays, int breakMinutes) {
        WorkPolicy p = new WorkPolicy();
        p.setName(name);
        p.setTimezone(timezone);
        p.setStandardDailyMinutes(daily);
        p.setOvertimeThresholdMinutes(overtimeThreshold);
        p.setStandardWeeklyDays(weeklyDays);
        p.setDefaultUnpaidBreakMinutes(breakMinutes);
        return p;
    }

    private Employee saveEmployee(String code, String firstName, String lastName, String email,
                                  String rawPassword, WorkPolicy policy, Department department,
                                  Employee manager, EmployeeRole role, String jobTitle) {
        Employee employee = new Employee();
        employee.setEmployeeCode(code);
        employee.setFirstName(firstName);
        employee.setLastName(lastName);
        employee.setEmail(email);
        employee.setPasswordHash(passwordEncoder.encode(rawPassword));
        employee.setJobTitle(jobTitle);
        employee.setDepartment(department);
        employee.setManager(manager);
        employee.setWorkPolicy(policy);
        employee.setRole(role);
        employee.setJoiningDate(LocalDate.now().minusMonths(14));
        employee.setActive(true);
        return employeeRepository.save(employee);
    }

    private void saveBalance(Employee employee, LeaveType type, int year, int totalDays) {
        LeaveBalance balance = new LeaveBalance();
        balance.setEmployee(employee);
        balance.setLeaveType(type);
        balance.setBalanceYear(year);
        balance.setTotalDays(totalDays);
        balance.setUsedDays(0);
        leaveBalanceRepository.save(balance);
    }

    /** Three past weeks of completed Mon-Fri sessions plus some overtime; two employees clocked in today. */
    private void seedAttendance(List<Employee> staff) {
        LocalDate thisMonday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        for (int wi = 3; wi >= 0; wi--) {
            LocalDate monday = thisMonday.minusWeeks(wi);
            for (Employee emp : staff) {
                ZoneId zone = ZoneId.of(emp.getWorkPolicy().getTimezone());
                int threshold = emp.getWorkPolicy().getOvertimeThresholdMinutes();
                for (int dow = 0; dow < 5; dow++) {
                    LocalDate day = monday.plusDays(dow);
                    if (day.isAfter(LocalDate.now())) {
                        continue;
                    }
                    if (day.equals(LocalDate.now()) && (emp.getEmployeeCode().equals("EMP-2001")
                            || emp.getEmployeeCode().equals("EMP-2005"))) {
                        // Clocked in today, session still open.
                        Attendance open = new Attendance();
                        open.setEmployee(emp);
                        open.setWorkDate(day);
                        open.setClockInAt(day.atTime(LocalTime.of(9, 0)).atZone(zone).toInstant());
                        open.setStatus(AttendanceStatus.OPEN);
                        attendanceRepository.save(open);
                        continue;
                    }
                    int extraMinutes = (dow == 4 && wi % 2 == 0) ? 60 : 0; // occasional Friday overtime
                    LocalTime start = LocalTime.of(9, 0);
                    int workedMinutes = 480 + extraMinutes;
                    int breakMinutes = 30;
                    LocalTime end = start.plusMinutes(workedMinutes + breakMinutes);

                    Attendance session = new Attendance();
                    session.setEmployee(emp);
                    session.setWorkDate(day);
                    session.setClockInAt(day.atTime(start).atZone(zone).toInstant());
                    session.setClockOutAt(day.atTime(end).atZone(zone).toInstant());
                    session.setUnpaidBreakMinutes(breakMinutes);
                    session.setTotalWorkedMinutes(workedMinutes);
                    int regular = Math.min(workedMinutes, threshold);
                    session.setRegularMinutes(regular);
                    session.setOvertimeMinutes(workedMinutes - regular);
                    session.setStatus(AttendanceStatus.COMPLETED);
                    attendanceRepository.save(session);
                }
            }
        }
    }

    /** Prior-week timesheets in DRAFT, SUBMITTED, APPROVED and REJECTED states. */
    private void seedTimesheets(List<Employee> staff, Employee manager1, Employee manager2) {
        LocalDate lastMonday = LocalDate.now()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1);
        LocalDate weekEnd = lastMonday.plusDays(6);

        int index = 0;
        for (Employee emp : staff) {
            Timesheet sheet = new Timesheet();
            sheet.setEmployee(emp);
            sheet.setWeekStartDate(lastMonday);
            sheet.setWeekEndDate(weekEnd);

            List<Attendance> sessions = attendanceRepository
                    .findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscClockInAtAsc(
                            emp.getId(), lastMonday, weekEnd);
            int total = 0;
            int regular = 0;
            int overtime = 0;
            var byDate = new java.util.LinkedHashMap<LocalDate, int[]>();
            for (Attendance s : sessions) {
                if (s.getStatus() != AttendanceStatus.COMPLETED) {
                    continue;
                }
                int[] t = byDate.computeIfAbsent(s.getWorkDate(), d -> new int[3]);
                t[0] += s.getTotalWorkedMinutes();
                t[1] += s.getRegularMinutes();
                t[2] += s.getOvertimeMinutes();
            }
            for (var entry : byDate.entrySet()) {
                TimesheetEntry snapshot = new TimesheetEntry();
                snapshot.setWorkDate(entry.getKey());
                snapshot.setTotalWorkedMinutes(entry.getValue()[0]);
                snapshot.setRegularMinutes(entry.getValue()[1]);
                snapshot.setOvertimeMinutes(entry.getValue()[2]);
                sheet.addEntry(snapshot);
                total += entry.getValue()[0];
                regular += entry.getValue()[1];
                overtime += entry.getValue()[2];
            }
            sheet.setTotalWorkedMinutes(total);
            sheet.setRegularMinutes(regular);
            sheet.setOvertimeMinutes(overtime);

            Employee manager = emp.getManager();
            switch (index % 4) {
                case 0 -> {
                    sheet.setStatus(TimesheetStatus.APPROVED);
                    sheet.setSubmittedAt(Instant.now().minusSeconds(86400 * 4L));
                    sheet.setReviewedAt(Instant.now().minusSeconds(86400 * 3L));
                    sheet.setReviewedBy(manager);
                }
                case 1 -> {
                    sheet.setStatus(TimesheetStatus.SUBMITTED);
                    sheet.setSubmittedAt(Instant.now().minusSeconds(86400 * 2L));
                }
                case 2 -> {
                    sheet.setStatus(TimesheetStatus.REJECTED);
                    sheet.setSubmittedAt(Instant.now().minusSeconds(86400 * 4L));
                    sheet.setReviewedAt(Instant.now().minusSeconds(86400 * 3L));
                    sheet.setReviewedBy(manager);
                    sheet.setRejectionReason("Friday overtime exceeds the project plan; please verify.");
                }
                default -> sheet.setStatus(TimesheetStatus.DRAFT);
            }
            timesheetRepository.save(sheet);
            index++;
        }
    }

    private void seedLeaveRequests(Employee e1, Employee e5, Employee manager1, Employee manager2) {
        LocalDate nextMonday = LocalDate.now().with(TemporalAdjusters.next(DayOfWeek.MONDAY));

        LeaveRequest pending = new LeaveRequest();
        pending.setEmployee(e1);
        pending.setLeaveType(LeaveType.ANNUAL);
        pending.setStartDate(nextMonday);
        pending.setEndDate(nextMonday.plusDays(2));
        pending.setRequestedDays(3);
        pending.setReason("Family event");
        pending.setStatus(LeaveStatus.PENDING);
        leaveRequestRepository.save(pending);

        LeaveRequest approved = new LeaveRequest();
        approved.setEmployee(e5);
        approved.setLeaveType(LeaveType.SICK);
        approved.setStartDate(LocalDate.now().minusDays(10));
        approved.setEndDate(LocalDate.now().minusDays(9));
        approved.setRequestedDays(2);
        approved.setReason("Medical appointment");
        approved.setStatus(LeaveStatus.APPROVED);
        approved.setReviewedBy(manager2);
        approved.setReviewedAt(Instant.now().minusSeconds(86400 * 11L));
        leaveRequestRepository.save(approved);

        LeaveBalance sickBalance = leaveBalanceRepository
                .findByEmployeeIdAndLeaveTypeAndBalanceYear(e5.getId(), LeaveType.SICK,
                        approved.getStartDate().getYear())
                .orElseThrow();
        sickBalance.setUsedDays(2);
        leaveBalanceRepository.save(sickBalance);
    }
}
