package com.workledger.leave;

import com.workledger.leave.dto.LeaveBalanceResponse;
import com.workledger.leave.dto.LeaveCreateRequest;
import com.workledger.leave.dto.LeaveResponse;
import com.workledger.security.CurrentEmployeeProvider;
import com.workledger.timesheet.dto.RejectRequest;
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

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/leaves")
@Tag(name = "Leave")
public class LeaveApiController {

    private final LeaveService leaveService;
    private final CurrentEmployeeProvider currentEmployee;

    public LeaveApiController(LeaveService leaveService, CurrentEmployeeProvider currentEmployee) {
        this.leaveService = leaveService;
        this.currentEmployee = currentEmployee;
    }

    @PostMapping
    @Operation(summary = "Submit a leave request")
    public ResponseEntity<LeaveResponse> create(@Valid @RequestBody LeaveCreateRequest request) {
        LeaveRequest leave = leaveService.request(currentEmployee.currentEmployeeId(),
                request.leaveType(), request.startDate(), request.endDate(), request.reason());
        return ResponseEntity.status(HttpStatus.CREATED).body(LeaveResponse.from(leave));
    }

    @GetMapping("/me")
    @Operation(summary = "Leave history of the authenticated employee")
    public List<LeaveResponse> mine() {
        return leaveService.myRequests(currentEmployee.currentEmployeeId()).stream()
                .map(LeaveResponse::from)
                .toList();
    }

    @GetMapping("/pending")
    @Operation(summary = "Pending leave requests in the authenticated manager's team")
    public List<LeaveResponse> pending() {
        return leaveService.pendingForManager(currentEmployee.currentEmployeeId()).stream()
                .map(LeaveResponse::from)
                .toList();
    }

    @GetMapping("/balance")
    @Operation(summary = "Leave balances of the authenticated employee for the current year")
    public List<LeaveBalanceResponse> balance() {
        int year = LocalDate.now().getYear();
        return leaveService.balances(currentEmployee.currentEmployeeId(), year).stream()
                .map(LeaveBalanceResponse::from)
                .toList();
    }

    @PostMapping("/{id}/approve")
    @Operation(summary = "Approve a pending leave request (assigned manager only)")
    public LeaveResponse approve(@PathVariable Long id) {
        return LeaveResponse.from(leaveService.approve(id, currentEmployee.currentEmployeeId()));
    }

    @PostMapping("/{id}/reject")
    @Operation(summary = "Reject a pending leave request with a mandatory reason")
    public LeaveResponse reject(@PathVariable Long id, @Valid @RequestBody RejectRequest request) {
        return LeaveResponse.from(leaveService.reject(id, currentEmployee.currentEmployeeId(), request.reason()));
    }

    @PostMapping("/{id}/cancel")
    @Operation(summary = "Cancel the authenticated employee's own pending request")
    public LeaveResponse cancel(@PathVariable Long id) {
        return LeaveResponse.from(leaveService.cancel(id, currentEmployee.currentEmployeeId()));
    }
}
