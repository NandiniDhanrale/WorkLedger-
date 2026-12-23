package com.workledger.timesheet;

import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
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

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;

@Controller
@RequestMapping("/timesheets")
public class TimesheetWebController {

    private final TimesheetService timesheetService;
    private final CurrentEmployeeProvider currentEmployee;

    public TimesheetWebController(TimesheetService timesheetService,
                                  CurrentEmployeeProvider currentEmployee) {
        this.timesheetService = timesheetService;
        this.currentEmployee = currentEmployee;
    }

    @GetMapping
    public String list(Model model) {
        Long employeeId = currentEmployee.currentEmployeeId();
        model.addAttribute("timesheets", timesheetService.myTimesheets(employeeId));
        model.addAttribute("suggestedWeekStart",
                LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).minusWeeks(1));
        return "employee/timesheets";
    }

    @PostMapping
    public String create(@RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate weekStartDate,
                         RedirectAttributes redirectAttributes) {
        try {
            Timesheet created = timesheetService.generate(currentEmployee.currentEmployeeId(), weekStartDate);
            redirectAttributes.addFlashAttribute("successMessage", "Timesheet created for week of " + weekStartDate);
            return "redirect:/timesheets/" + created.getId();
        } catch (DuplicateResourceException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/timesheets";
        }
    }

    @GetMapping("/{id}")
    public String detail(@PathVariable Long id, Model model, RedirectAttributes redirectAttributes) {
        try {
            Timesheet timesheet = timesheetService.getVisible(id, currentEmployee.currentEmployeeId());
            model.addAttribute("timesheet", timesheet);
            model.addAttribute("isOwner",
                    timesheet.getEmployee().getId().equals(currentEmployee.currentEmployeeId()));
            model.addAttribute("crumbs", List.of(
                    List.of("Timesheets", "/timesheets"),
                    List.of("Week of " + timesheet.getWeekStartDate(), "")));
            return "employee/timesheet-detail";
        } catch (AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
            return "redirect:/timesheets";
        }
    }

    @PostMapping("/{id}/submit")
    public String submit(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            timesheetService.submit(id, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Timesheet submitted for approval.");
        } catch (InvalidStateTransitionException | BusinessRuleException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/timesheets/" + id;
    }

    @PostMapping("/{id}/revise")
    public String revise(@PathVariable Long id, RedirectAttributes redirectAttributes) {
        try {
            timesheetService.revise(id, currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage",
                    "Timesheet returned to draft with refreshed attendance entries.");
        } catch (InvalidStateTransitionException | AccessDeniedException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/timesheets/" + id;
    }
}
