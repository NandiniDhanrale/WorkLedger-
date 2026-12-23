package com.workledger.dashboard;

import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeService;
import com.workledger.security.CurrentEmployeeProvider;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class EmployeeDashboardController {

    private final DashboardService dashboardService;
    private final EmployeeService employeeService;
    private final CurrentEmployeeProvider currentEmployee;

    public EmployeeDashboardController(DashboardService dashboardService,
                                       EmployeeService employeeService,
                                       CurrentEmployeeProvider currentEmployee) {
        this.dashboardService = dashboardService;
        this.employeeService = employeeService;
        this.currentEmployee = currentEmployee;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        Long employeeId = currentEmployee.currentEmployeeId();
        model.addAttribute("dash", dashboardService.employeeDashboard(employeeId));
        model.addAttribute("employee", employeeService.getById(employeeId));
        return "employee/dashboard";
    }

    @GetMapping("/profile")
    public String profile(Model model) {
        Employee employee = employeeService.getById(currentEmployee.currentEmployeeId());
        model.addAttribute("employee", employee);
        return "employee/profile";
    }
}
