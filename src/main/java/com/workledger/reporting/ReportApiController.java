package com.workledger.reporting;

import com.workledger.reporting.dto.DepartmentReportRow;
import com.workledger.reporting.dto.MonthlyReportRow;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/reports")
@Tag(name = "Reports")
public class ReportApiController {

    private final ReportService reportService;

    public ReportApiController(ReportService reportService) {
        this.reportService = reportService;
    }

    @GetMapping("/monthly")
    @Operation(summary = "Approved-hours monthly report per employee (admin only)")
    public List<MonthlyReportRow> monthly(@RequestParam int year,
                                          @RequestParam int month,
                                          @RequestParam(required = false) Long departmentId,
                                          @RequestParam(required = false) Long employeeId) {
        validateMonth(month);
        return reportService.monthlyReport(year, month, departmentId, employeeId);
    }

    @GetMapping("/department")
    @Operation(summary = "Approved-hours monthly report per department (admin only)")
    public List<DepartmentReportRow> department(@RequestParam int year, @RequestParam int month) {
        validateMonth(month);
        return reportService.departmentReport(year, month);
    }

    @GetMapping("/monthly/export")
    @Operation(summary = "CSV export of the monthly report (formula-injection safe)")
    public ResponseEntity<String> export(@RequestParam int year,
                                         @RequestParam int month,
                                         @RequestParam(required = false) Long departmentId,
                                         @RequestParam(required = false) Long employeeId) {
        validateMonth(month);
        String csv = reportService.monthlyCsv(year, month, departmentId, employeeId);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"workledger-report-" + year + "-" + month + ".csv\"")
                .contentType(MediaType.parseMediaType("text/csv"))
                .body(csv);
    }

    private void validateMonth(int month) {
        if (month < 1 || month > 12) {
            throw new IllegalArgumentException("Month must be between 1 and 12");
        }
    }
}
