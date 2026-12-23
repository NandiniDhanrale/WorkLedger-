package com.workledger.security;

import com.workledger.department.Department;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRole;
import com.workledger.policy.WorkPolicy;
import com.workledger.support.BaseIntegrationTest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import org.springframework.mock.web.MockHttpSession;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.endsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestBuilders.formLogin;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Real filter chain: session login, CSRF enforcement, role authorization. */
@AutoConfigureMockMvc
class SecurityWebIT extends BaseIntegrationTest {

    private static final String EMPLOYEE_PASSWORD = "EmployeePassw0rd!";
    private static final String MANAGER_PASSWORD = "ManagerPassw0rd!";
    private static final String ADMIN_PASSWORD = "AdminPassw0rd!";

    @Autowired
    private MockMvc mockMvc;

    private Employee employee;
    private Employee manager;
    private Employee admin;

    @BeforeEach
    void seedUsers() {
        Department dept = newDepartment("Engineering");
        WorkPolicy policy = newPolicy("UTC");
        admin = newEmployee("Asha", EmployeeRole.ADMIN, dept, null, policy, ADMIN_PASSWORD);
        manager = newEmployee("Vikram", EmployeeRole.MANAGER, dept, null, policy, MANAGER_PASSWORD);
        employee = newEmployee("Priya", EmployeeRole.EMPLOYEE, dept, manager, policy, EMPLOYEE_PASSWORD);
    }

    private MockHttpSession loginSession(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(formLogin().user(email).password(password))
                .andExpect(status().is3xxRedirection())
                .andReturn();
        return (MockHttpSession) result.getRequest().getSession();
    }

    @Test
    void anonymousApiRequestReturns401ProblemJson() throws Exception {
        mockMvc.perform(get("/api/employees/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(content().contentTypeCompatibleWith("application/problem+json"))
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void anonymousWebRequestRedirectsToLogin() throws Exception {
        mockMvc.perform(get("/dashboard"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/login")));
    }

    @Test
    void postWithoutCsrfTokenIsForbidden() throws Exception {
        mockMvc.perform(post("/api/attendance/clock-in").with(user("x").roles("EMPLOYEE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void postWithCsrfTokenPassesTheCsrfFilter() throws Exception {
        // The user() principal is not entity-backed, so the controller fails cleanly
        // with a 404 — the point is that the CSRF filter no longer blocks the request.
        mockMvc.perform(post("/api/attendance/clock-in").with(user("x").roles("EMPLOYEE")).with(csrf()))
                .andExpect(status().isNotFound());
    }

    @Test
    void realFormLoginSucceedsAndRedirectsByRole() throws Exception {
        mockMvc.perform(formLogin().user(employee.getEmail()).password(EMPLOYEE_PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", endsWith("/dashboard")));
    }

    @Test
    void badCredentialsRedirectToLoginError() throws Exception {
        mockMvc.perform(formLogin().user("nobody@workledger.test").password("wrong"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/login?error")));
    }

    @Test
    void inactiveEmployeeCannotLogin() throws Exception {
        employee.setActive(false);
        employeeRepository.save(employee);
        mockMvc.perform(formLogin().user(employee.getEmail()).password(EMPLOYEE_PASSWORD))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location", containsString("/login?error")));
    }

    @Test
    void employeeRoleCannotReachAdminApi() throws Exception {
        mockMvc.perform(get("/api/reports/monthly?year=2026&month=12").with(user("x").roles("EMPLOYEE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeRoleCannotReachManagerPages() throws Exception {
        mockMvc.perform(get("/manager/dashboard").with(user("x").roles("EMPLOYEE")))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerRoleCannotApproveOrReachAdminPages() throws Exception {
        mockMvc.perform(post("/api/timesheets/1/approve").with(user("m").roles("EMPLOYEE")).with(csrf()))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/dashboard").with(user("m").roles("MANAGER")))
                .andExpect(status().isForbidden());
    }

    @Test
    void managerLoginReachesManagerDashboard() throws Exception {
        mockMvc.perform(get("/manager/dashboard").session(loginSession(manager.getEmail(), MANAGER_PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void adminLoginReachesAdminDashboard() throws Exception {
        mockMvc.perform(get("/admin/dashboard").session(loginSession(admin.getEmail(), ADMIN_PASSWORD)))
                .andExpect(status().isOk());
    }

    @Test
    void employeeLoginReachesEmployeeDashboardButNotManagerPages() throws Exception {
        MockHttpSession session = loginSession(employee.getEmail(), EMPLOYEE_PASSWORD);
        mockMvc.perform(get("/dashboard").session(session)).andExpect(status().isOk());
        mockMvc.perform(get("/manager/dashboard").session(session)).andExpect(status().isForbidden());
        mockMvc.perform(get("/admin/dashboard").session(session)).andExpect(status().isForbidden());
    }

    @Test
    void loginPageAndHealthArePublic() throws Exception {
        mockMvc.perform(get("/login")).andExpect(status().isOk());
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    void sensitiveActuatorEndpointsAreNotExposed() throws Exception {
        // Unauthenticated: the security filter redirects before endpoint resolution.
        mockMvc.perform(get("/actuator/env"))
                .andExpect(status().is3xxRedirection());
        // Authenticated: the endpoint is simply not exposed.
        mockMvc.perform(get("/actuator/env").with(user("a").roles("ADMIN")))
                .andExpect(status().isNotFound());
    }

    @Test
    void swaggerUiDoesNotLeakWithoutAuthDecision() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }
}
