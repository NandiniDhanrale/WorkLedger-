package com.workledger.dashboard;

import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.common.exception.ResourceNotFoundException;
import com.workledger.department.DepartmentService;
import com.workledger.employee.EmployeeRole;
import com.workledger.employee.EmployeeService;
import com.workledger.employee.dto.EmployeeCreateRequest;
import com.workledger.employee.dto.EmployeeUpdateRequest;
import com.workledger.leave.LeaveService;
import com.workledger.leave.LeaveType;
import com.workledger.policy.WorkPolicy;
import com.workledger.policy.WorkPolicyService;
import com.workledger.reporting.ReportService;
import com.workledger.security.CurrentEmployeeProvider;
import com.workledger.timesheet.TimesheetStatus;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;

import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.LocalDate;

@Controller
@RequestMapping("/admin")
public class AdminWebController {

    private final DashboardService dashboardService;
    private final EmployeeService employeeService;
    private final DepartmentService departmentService;
    private final WorkPolicyService workPolicyService;
    private final LeaveService leaveService;
    private final ReportService reportService;
    private final AuditService auditService;
    private final CurrentEmployeeProvider currentEmployee;

    public AdminWebController(DashboardService dashboardService,
                              EmployeeService employeeService,
                              DepartmentService departmentService,
                              WorkPolicyService workPolicyService,
                              LeaveService leaveService,
                              ReportService reportService,
                              AuditService auditService,
                              CurrentEmployeeProvider currentEmployee) {
        this.dashboardService = dashboardService;
        this.employeeService = employeeService;
        this.departmentService = departmentService;
        this.workPolicyService = workPolicyService;
        this.leaveService = leaveService;
        this.reportService = reportService;
        this.auditService = auditService;
        this.currentEmployee = currentEmployee;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        model.addAttribute("dash", dashboardService.adminDashboard());
        return "admin/dashboard";
    }

    // ---------- Employees ----------

    @GetMapping("/employees")
    public String employees(@RequestParam(required = false) String search,
                            @RequestParam(required = false) Long departmentId,
                            @RequestParam(required = false) EmployeeRole role,
                            @RequestParam(defaultValue = "0") int page,
                            Model model) {
        model.addAttribute("page", employeeService.search(search, departmentId, role,
                PageRequest.of(page, 15, Sort.by("lastName").ascending())));
        model.addAttribute("departments", departmentService.listAll());
        model.addAttribute("roles", EmployeeRole.values());
        model.addAttribute("search", search);
        model.addAttribute("selectedDepartmentId", departmentId);
        model.addAttribute("selectedRole", role);
        return "admin/employees";
    }

    @GetMapping("/employees/new")
    public String newEmployee(Model model) {
        addEmployeeFormReferenceData(model);
        model.addAttribute("crumbs", List.of(
                List.of("Employees", "/admin/employees"),
                List.of("New", "")));
        return "admin/employee-form";
    }

    @PostMapping("/employees")
    public String createEmployee(@RequestParam String employeeCode,
                                 @RequestParam String firstName,
                                 @RequestParam String lastName,
                                 @RequestParam String email,
                                 @RequestParam String password,
                                 @RequestParam(required = false) String phone,
                                 @RequestParam(required = false) String jobTitle,
                                 @RequestParam(required = false) Long departmentId,
                                 @RequestParam(required = false) Long managerId,
                                 @RequestParam(required = false) Long workPolicyId,
                                 @RequestParam EmployeeRole role,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate joiningDate,
                                 RedirectAttributes redirectAttributes) {
        try {
            var request = new EmployeeCreateRequest(employeeCode, firstName, lastName, email, password,
                    phone, jobTitle, departmentId, managerId, workPolicyId, role, joiningDate);
            employeeService.create(request, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Employee account created.");
            return "redirect:/admin/employees";
        } catch (DuplicateResourceException | BusinessRuleException | ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/admin/employees/new";
        }
    }

    @GetMapping("/employees/{id}/edit")
    public String editEmployee(@PathVariable Long id, Model model) {
        model.addAttribute("employee", employeeService.getById(id));
        addEmployeeFormReferenceData(model);
        model.addAttribute("crumbs", List.of(
                List.of("Employees", "/admin/employees"),
                List.of("Edit", "")));
        return "admin/employee-edit";
    }

    @PostMapping("/employees/{id}")
    public String updateEmployee(@PathVariable Long id,
                                 @RequestParam String firstName,
                                 @RequestParam String lastName,
                                 @RequestParam String email,
                                 @RequestParam(required = false) String password,
                                 @RequestParam(required = false) String phone,
                                 @RequestParam(required = false) String jobTitle,
                                 @RequestParam(required = false) Long departmentId,
                                 @RequestParam(required = false) Long managerId,
                                 @RequestParam(required = false) Long workPolicyId,
                                 @RequestParam EmployeeRole role,
                                 @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate joiningDate,
                                 @RequestParam(defaultValue = "false") boolean active,
                                 RedirectAttributes redirectAttributes) {
        try {
            var request = new EmployeeUpdateRequest(firstName, lastName, email,
                    (password == null || password.isBlank()) ? null : password,
                    phone, jobTitle, departmentId, managerId, workPolicyId, role, joiningDate, active);
            employeeService.update(id, request, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Employee updated.");
            return "redirect:/admin/employees";
        } catch (DuplicateResourceException | BusinessRuleException | ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/admin/employees/" + id + "/edit";
        }
    }

    // ---------- Departments ----------

    @GetMapping("/departments")
    public String departments(Model model) {
        model.addAttribute("departments", departmentService.listAll());
        return "admin/departments";
    }

    @PostMapping("/departments")
    public String createDepartment(@RequestParam String name,
                                   @RequestParam(required = false) String description,
                                   RedirectAttributes redirectAttributes) {
        try {
            departmentService.create(name, description);
            redirectAttributes.addFlashAttribute("successMessage", "Department created.");
        } catch (DuplicateResourceException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/departments";
    }

    @PostMapping("/departments/{id}")
    public String updateDepartment(@PathVariable Long id,
                                   @RequestParam String name,
                                   @RequestParam(required = false) String description,
                                   RedirectAttributes redirectAttributes) {
        try {
            departmentService.update(id, name, description);
            redirectAttributes.addFlashAttribute("successMessage", "Department updated.");
        } catch (DuplicateResourceException | ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/departments";
    }

    // ---------- Work policies ----------

    @GetMapping("/policies")
    public String policies(Model model) {
        model.addAttribute("policies", workPolicyService.listAll());
        return "admin/policies";
    }

    @PostMapping("/policies")
    public String createPolicy(@RequestParam String name,
                               @RequestParam String timezone,
                               @RequestParam int standardDailyMinutes,
                               @RequestParam int overtimeThresholdMinutes,
                               @RequestParam int standardWeeklyDays,
                               @RequestParam int defaultUnpaidBreakMinutes,
                               RedirectAttributes redirectAttributes) {
        try {
            WorkPolicy policy = new WorkPolicy();
            policy.setName(name);
            policy.setTimezone(timezone);
            policy.setStandardDailyMinutes(standardDailyMinutes);
            policy.setOvertimeThresholdMinutes(overtimeThresholdMinutes);
            policy.setStandardWeeklyDays(standardWeeklyDays);
            policy.setDefaultUnpaidBreakMinutes(defaultUnpaidBreakMinutes);
            workPolicyService.create(policy, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Work policy created.");
        } catch (DuplicateResourceException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/policies";
    }

    @PostMapping("/policies/{id}")
    public String updatePolicy(@PathVariable Long id,
                               @RequestParam String name,
                               @RequestParam String timezone,
                               @RequestParam int standardDailyMinutes,
                               @RequestParam int overtimeThresholdMinutes,
                               @RequestParam int standardWeeklyDays,
                               @RequestParam int defaultUnpaidBreakMinutes,
                               RedirectAttributes redirectAttributes) {
        try {
            WorkPolicy input = new WorkPolicy();
            input.setName(name);
            input.setTimezone(timezone);
            input.setStandardDailyMinutes(standardDailyMinutes);
            input.setOvertimeThresholdMinutes(overtimeThresholdMinutes);
            input.setStandardWeeklyDays(standardWeeklyDays);
            input.setDefaultUnpaidBreakMinutes(defaultUnpaidBreakMinutes);
            workPolicyService.update(id, input, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Work policy updated.");
        } catch (DuplicateResourceException | BusinessRuleException | ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/policies";
    }

    // ---------- Leave balances ----------

    @GetMapping("/leave-balances")
    public String leaveBalances(Model model) {
        model.addAttribute("employees", employeeService.search(null, null, null,
                PageRequest.of(0, 200, Sort.by("lastName"))).getContent());
        model.addAttribute("leaveTypes", LeaveType.values());
        model.addAttribute("currentYear", LocalDate.now().getYear());
        return "admin/leave-balances";
    }

    @PostMapping("/leave-balances")
    public String upsertLeaveBalance(@RequestParam Long employeeId,
                                     @RequestParam LeaveType leaveType,
                                     @RequestParam int balanceYear,
                                     @RequestParam int totalDays,
                                     RedirectAttributes redirectAttributes) {
        try {
            leaveService.upsertBalance(employeeId, leaveType, balanceYear, totalDays);
            redirectAttributes.addFlashAttribute("successMessage", "Leave balance saved.");
        } catch (BusinessRuleException | ResourceNotFoundException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/admin/leave-balances";
    }

    // ---------- Reports ----------

    @GetMapping("/reports")
    public String reports(@RequestParam(required = false) Integer year,
                          @RequestParam(required = false) Integer month,
                          @RequestParam(required = false) Long departmentId,
                          @RequestParam(required = false) Long employeeId,
                          @RequestParam(required = false) TimesheetStatus status,
                          Model model) {
        int effectiveYear = year != null ? year : LocalDate.now().getYear();
        int effectiveMonth = month != null ? month : LocalDate.now().getMonthValue();

        model.addAttribute("monthlyRows", reportService.monthlyReport(effectiveYear, effectiveMonth, departmentId, employeeId));
        model.addAttribute("departmentRows", reportService.departmentReport(effectiveYear, effectiveMonth));
        model.addAttribute("leaveUtilization", reportService.leaveUtilization(effectiveYear));
        model.addAttribute("timesheetSummary", reportService.timesheetSummary(
                status != null ? status : TimesheetStatus.APPROVED, PageRequest.of(0, 25)));
        model.addAttribute("departments", departmentService.listAll());
        model.addAttribute("selectedYear", effectiveYear);
        model.addAttribute("selectedMonth", effectiveMonth);
        model.addAttribute("selectedDepartmentId", departmentId);
        model.addAttribute("selectedStatus", status != null ? status : TimesheetStatus.APPROVED);
        model.addAttribute("statuses", TimesheetStatus.values());
        return "admin/reports";
    }

    // ---------- Audit log ----------

    @GetMapping("/audit")
    public String audit(@RequestParam(required = false) String entityType,
                        @RequestParam(required = false) Long actorId,
                        @RequestParam(defaultValue = "0") int page,
                        Model model) {
        model.addAttribute("page", auditService.search(entityType, actorId, PageRequest.of(page, 25)));
        model.addAttribute("selectedEntityType", entityType);
        model.addAttribute("selectedActorId", actorId);
        return "admin/audit";
    }

    private void addEmployeeFormReferenceData(Model model) {
        model.addAttribute("departments", departmentService.listAll());
        model.addAttribute("policies", workPolicyService.listAll());
        model.addAttribute("managers", employeeService.search(null, null, EmployeeRole.MANAGER,
                PageRequest.of(0, 100)).getContent());
        model.addAttribute("roles", EmployeeRole.values());
    }
}
