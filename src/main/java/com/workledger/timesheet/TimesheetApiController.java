package com.workledger.timesheet;

import com.workledger.security.CurrentEmployeeProvider;
import com.workledger.timesheet.dto.RejectRequest;
import com.workledger.timesheet.dto.TimesheetCreateRequest;
import com.workledger.timesheet.dto.TimesheetResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/timesheets")
@Tag(name = "Timesheets")
public class TimesheetApiController {

    private final TimesheetService timesheetService;
    private final CurrentEmployeeProvider currentEmployee;

    public TimesheetApiController(TimesheetService timesheetService,
                                  CurrentEmployeeProvider currentEmployee) {
        this.timesheetService = timesheetService;
        this.currentEmployee = currentEmployee;
    }

    @PostMapping
    @Operation(summary = "Generate a weekly timesheet from completed attendance")
    public ResponseEntity<TimesheetResponse> create(@Valid @RequestBody TimesheetCreateRequest request) {
        Timesheet timesheet = timesheetService.generate(
                currentEmployee.currentEmployeeId(), request.weekStartDate());
        return ResponseEntity.status(HttpStatus.CREATED).body(TimesheetResponse.from(timesheet));
    }

    @GetMapping("/me")
    @Operation(summary = "Timesheets of the authenticated employee")
    public List<TimesheetResponse> mine() {
        return timesheetService.myTimesheets(currentEmployee.currentEmployeeId()).stream()
                .map(TimesheetResponse::from)
                .toList();
    }

    @GetMapping("/pending")
    @Operation(summary = "Submitted timesheets awaiting the authenticated manager's review")
    public List<TimesheetResponse> pending() {
        return timesheetService.pendingForManager(currentEmployee.currentEmployeeId()).stream()
                .map(TimesheetResponse::from)
                .toList();
    }

    @GetMapping("/{id}")
    @Operation(summary = "Timesheet detail (owner, assigned manager, or admin)")
    public TimesheetResponse detail(@PathVariable Long id) {
        return TimesheetResponse.from(
                timesheetService.getVisible(id, currentEmployee.currentEmployeeId()));
    }

    @PostMapping("/{id}/submit")
    @Operation(summary = "Submit a draft timesheet for approval")
    public TimesheetResponse submit(@PathVariable Long id) {
        return TimesheetResponse.from(
                timesheetService.submit(id, currentEmployee.currentEmployeeId()));
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a submitted timesheet (assigned manager only)")
    public TimesheetResponse approve(@PathVariable Long id) {
        return TimesheetResponse.from(
                timesheetService.approve(id, currentEmployee.currentEmployeeId()));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a submitted timesheet with a mandatory reason")
    public TimesheetResponse reject(@PathVariable Long id, @Valid @RequestBody RejectRequest request) {
        return TimesheetResponse.from(
                timesheetService.reject(id, currentEmployee.currentEmployeeId(), request.reason()));
    }

    @PostMapping("/{id}/revise")
    @Operation(summary = "Return a rejected timesheet to draft with a refreshed snapshot")
    public TimesheetResponse revise(@PathVariable Long id) {
        return TimesheetResponse.from(
                timesheetService.revise(id, currentEmployee.currentEmployeeId()));
    }
}
