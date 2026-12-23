package com.workledger.attendance;

import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.security.CurrentEmployeeProvider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.time.YearMonth;

@Controller
@RequestMapping("/attendance")
public class AttendanceWebController {

    private final AttendanceService attendanceService;
    private final CurrentEmployeeProvider currentEmployee;

    public AttendanceWebController(AttendanceService attendanceService,
                                   CurrentEmployeeProvider currentEmployee) {
        this.attendanceService = attendanceService;
        this.currentEmployee = currentEmployee;
    }

    @GetMapping
    public String history(@RequestParam(defaultValue = "0") int page,
                          @RequestParam(required = false) String month,
                          Model model) {
        Long employeeId = currentEmployee.currentEmployeeId();
        YearMonth selectedMonth = (month != null && !month.isBlank())
                ? YearMonth.parse(month) : YearMonth.now();
        Page<Attendance> attendancePage = attendanceService.history(employeeId, PageRequest.of(page, 15));
        model.addAttribute("page", attendancePage);
        model.addAttribute("monthly", attendanceService.monthlyHistory(employeeId, selectedMonth));
        model.addAttribute("selectedMonth", selectedMonth);
        model.addAttribute("activeSession", attendanceService.activeSession(employeeId));
        return "employee/attendance";
    }

    @PostMapping("/clock-in")
    public String clockIn(RedirectAttributes redirectAttributes) {
        try {
            attendanceService.clockIn(currentEmployee.currentEmployeeId());
            redirectAttributes.addFlashAttribute("successMessage", "Clocked in successfully.");
        } catch (DuplicateResourceException | BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/dashboard";
    }

    @PostMapping("/clock-out")
    public String clockOut(@RequestParam(required = false) Integer unpaidBreakMinutes,
                           RedirectAttributes redirectAttributes) {
        try {
            attendanceService.clockOut(currentEmployee.currentEmployeeId(), unpaidBreakMinutes);
            redirectAttributes.addFlashAttribute("successMessage", "Clocked out successfully.");
        } catch (BusinessRuleException ex) {
            redirectAttributes.addFlashAttribute("errorMessage", ex.getMessage());
        }
        return "redirect:/dashboard";
    }
}
