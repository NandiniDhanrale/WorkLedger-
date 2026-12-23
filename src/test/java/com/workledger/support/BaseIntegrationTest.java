package com.workledger.support;

import com.workledger.department.Department;
import com.workledger.department.DepartmentRepository;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import com.workledger.employee.EmployeeRole;
import com.workledger.policy.WorkPolicy;
import com.workledger.policy.WorkPolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.time.LocalDate;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Base class for integration tests backed by the local PostgreSQL
 * {@code workledger_test} database (schema managed by Flyway). Every test
 * starts from empty tables; the web layer, security filters and services all
 * run exactly as in production.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class BaseIntegrationTest {

    private static final AtomicInteger SEQUENCE = new AtomicInteger(1000);

    @Autowired
    protected JdbcTemplate jdbc;
    @Autowired
    protected EmployeeRepository employeeRepository;
    @Autowired
    protected DepartmentRepository departmentRepository;
    @Autowired
    protected WorkPolicyRepository workPolicyRepository;
    @Autowired
    protected PasswordEncoder passwordEncoder;

    @BeforeEach
    void wipeDatabase() {
        jdbc.execute("TRUNCATE audit_logs, leave_requests, leave_balances, timesheet_entries,"
                + " timesheets, attendance, employees, work_policies, departments"
                + " RESTART IDENTITY CASCADE");
    }

    protected Department newDepartment(String name) {
        Department d = new Department();
        d.setName(name);
        d.setDescription(name + " department");
        return departmentRepository.save(d);
    }

    protected WorkPolicy newPolicy(String timezone) {
        WorkPolicy p = new WorkPolicy();
        p.setName("Policy " + timezone + " #" + SEQUENCE.incrementAndGet());
        p.setTimezone(timezone);
        p.setStandardDailyMinutes(480);
        p.setOvertimeThresholdMinutes(480);
        p.setStandardWeeklyDays(5);
        p.setDefaultUnpaidBreakMinutes(30);
        return workPolicyRepository.save(p);
    }

    protected Employee newEmployee(String firstName, EmployeeRole role,
                                   Department department, Employee manager, WorkPolicy policy) {
        return newEmployee(firstName, role, department, manager, policy, "Passw0rd!" + SEQUENCE.get() + 1);
    }

    protected Employee newEmployee(String firstName, EmployeeRole role,
                                   Department department, Employee manager, WorkPolicy policy,
                                   String rawPassword) {
        int seq = SEQUENCE.incrementAndGet();
        Employee e = new Employee();
        e.setEmployeeCode("TST-" + seq);
        e.setFirstName(firstName);
        e.setLastName("Test" + seq);
        e.setEmail("test" + seq + "@workledger.test");
        e.setPasswordHash(passwordEncoder.encode(rawPassword));
        e.setRole(role);
        e.setDepartment(department);
        e.setManager(manager);
        e.setWorkPolicy(policy);
        e.setJoiningDate(LocalDate.now().minusMonths(6));
        e.setActive(true);
        return employeeRepository.save(e);
    }
}
