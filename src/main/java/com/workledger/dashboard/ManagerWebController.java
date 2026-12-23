package com.workledger.dashboard;

import com.workledger.attendance.AttendanceService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.InvalidStateTransitionException;
import com.workledger.leave.LeaveService;
import com.workledger.security.CurrentEmployeeProvider;
import com.workledger.timesheet.Timesheet;
import com.workledger.timesheet.TimesheetService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.AccessDeniedException;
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
@RequestMapping("/manager")
public class ManagerWebController {

    private final DashboardService dashboardService;
    private final AttendanceService attendanceService;
    private final TimesheetService timesheetService;
    private final LeaveService leaveService;
    private final CurrentEmployeeProvider currentEmployee;

    public ManagerWebController(DashboardService dashboardService,
                                AttendanceService attendanceService,
                                TimesheetService timesheetService,
                                LeaveService leaveService,
                                CurrentEmployeeProvider currentEmployee) {
        this.dashboardService = dashboardService;
        this.attendanceService = attendanceService;
        this.timesheetService = timesheetService;
        this.leaveService = leaveService;
        this.currentEmployee = currentEmployee;
    }

    @GetMapping("/dashboard")
    public String dashboard(Model model) {
        model.addAttribute("dash", dashboardService.managerDashboard(currentEmployee.currentEmployeeId()));
        return "manager/dashboard";
    }

    @GetMapping("/team")
    public String teamAttendance(@RequestParam(required = false)
                                 @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
                                 Model model) {
        Long managerId = currentEmployee.currentEmployeeId();
        LocalDate effectiveDate = date != null ? date
                : attendanceService.todayFor(currentEmployee.requireCurrentEmployee());
        model.addAttribute("attendance", attendanceService.teamAttendanceForDate(managerId, effectiveDate));
        model.addAttribute("selectedDate", effectiveDate);
        model.addAttribute("staleSessions", attendanceService.staleOpenSessions(effectiveDate));
        return "manager/team-attendance";
    }

    @GetMapping("/timesheets")
    public String timesheetQueue(Model model) {
        model.addAttribute("pending",
                timesheetService.pendingForManager(currentEmployee.currentEmployeeId()));
        return "manager/timesheet-queue";
    }

    @GetMapping("/timesheets/{id}")
    public String reviewTimesheet(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            Timesheet timesheet = timesheetService.getVisible(id, currentEmployee.currentEmployeeId());
            model.addAttribute("timesheet", timesheet);
            model.addAttribute("crumbs", List.of(
                    List.of("Timesheet approvals", "/manager/timesheets"),
                    List.of("Review", "")));
            return "manager/timesheet-review";
        } catch (AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/manager/timesheets";
        }
    }

    @PostMapping("/timesheets/{id}/approve")
    public String approveTimesheet(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            timesheetService.approve(id, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Timesheet approved.");
            return "redirect:/manager/timesheets";
        } catch (InvalidStateTransitionException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/manager/timesheets/" + id;
        }
    }

    @PostMapping("/timesheets/{id}/reject")
    public String rejectTimesheet(@PathVariable Long id,
                                  @RequestParam String reason,
                                  RedirectAttributes redirectAttributes) {
        try {
            timesheetService.reject(id, currentEmployee.currentEmployeeId(), reason);
            redirectAttributes.addFlashAttribute("successMessage", "Timesheet rejected.");
            return "redirect:/manager/timesheets";
        } catch (InvalidStateTransitionException | BusinessRuleException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/manager/timesheets/" + id;
        }
    }

    @GetMapping("/leaves")
    public String leaveQueue(Model model) {
        Long managerId = currentEmployee.currentEmployeeId();
        model.addAttribute("pending", leaveService.pendingForManager(managerId));
        model.addAttribute("teamRequests", leaveService.teamRequests(managerId));
        return "manager/leave-queue";
    }

    @PostMapping("/leaves/{id}/approve")
    public String approveLeave(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            leaveService.approve(id, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Leave request approved.");
        } catch (InvalidStateTransitionException | BusinessRuleException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/manager/leaves";
    }

    @PostMapping("/leaves/{id}/reject")
    public String rejectLeave(@PathVariable Long id,
                              @RequestParam String reason,
                              RedirectAttributes redirectAttributes) {
        try {
            leaveService.reject(id, currentEmployee.currentEmployeeId(), reason);
            redirectAttributes.addFlashAttribute("successMessage", "Leave request rejected.");
        } catch (InvalidStateTransitionException | BusinessRuleException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/manager/leaves";
    }
}
