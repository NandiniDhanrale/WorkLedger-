package com.workledger.leave;

import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.InvalidStateTransitionException;
import com.workledger.security.CurrentEmployeeProvider;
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
@RequestMapping("/leaves")
public class LeaveWebController {

    private final LeaveService leaveService;
    private final CurrentEmployeeProvider currentEmployee;

    public LeaveWebController(LeaveService leaveService, CurrentEmployeeProvider currentEmployee) {
        this.leaveService = leaveService;
        this.currentEmployee = currentEmployee;
    }

    @GetMapping
    public String list(Model model) {
        Long employeeId = currentEmployee.currentEmployeeId();
        model.addAttribute("requests", leaveService.myRequests(employeeId));
        model.addAttribute("balances", leaveService.balances(employeeId, LocalDate.now().getYear()));
        return "employee/leaves";
    }

    @GetMapping("/new")
    public String newRequest(Model model) {
        model.addAttribute("leaveTypes", LeaveType.values());
        model.addAttribute("crumbs", List.of(
                List.of("Leave", "/leaves"),
                List.of("New request", "")));
        return "employee/leave-new";
    }

    @PostMapping
    public String create(@RequestParam LeaveType leaveType,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
                         @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
                         @RequestParam(required = false) String reason,
                         RedirectAttributes redirectAttributes) {
        try {
            leaveService.request(currentEmployee.currentEmployeeId(), leaveType, startDate, endDate, reason);
            redirectAttributes.addFlashAttribute("successMessage", "Leave request submitted.");
            return "redirect:/leaves";
        } catch (BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/leaves/new";
        }
    }

    @PostMapping("/{id}/cancel")
    public String cancel(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            leaveService.cancel(id, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Leave request cancelled.");
        } catch (InvalidStateTransitionException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/leaves";
    }
}
