package com.workledger.attendance;

import com.workledger.attendance.dto.AttendanceResponse;
import com.workledger.attendance.dto.ClockOutRequest;
import com.workledger.security.CurrentEmployeeProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/attendance")
@Tag(name = "Attendance")
public class AttendanceApiController {

    private final AttendanceService attendanceService;
    private final CurrentEmployeeProvider currentEmployee;

    public AttendanceApiController(AttendanceService attendanceService,
                                   CurrentEmployeeProvider currentEmployee) {
        this.attendanceService = attendanceService;
        this.currentEmployee = currentEmployee;
    }

    @PostMapping("/clock-in")
    @Operation(summary = "Clock in the authenticated employee")
    public ResponseEntity<AttendanceResponse> clockIn() {
        Attendance attendance = attendanceService.clockIn(currentEmployee.currentEmployeeId());
        return ResponseEntity.status(HttpStatus.CREATED).body(AttendanceResponse.from(attendance));
    }

    @PostMapping("/clock-out")
    @Operation(summary = "Clock out the authenticated employee")
    public ResponseEntity<AttendanceResponse> clockOut(@Valid @RequestBody(required = false) ClockOutRequest request) {
        Integer breakMinutes = request != null ? request.unpaidBreakMinutes() : null;
        Attendance attendance = attendanceService.clockOut(currentEmployee.currentEmployeeId(), breakMinutes);
        return ResponseEntity.ok(AttendanceResponse.from(attendance));
    }

    @GetMapping("/me")
    @Operation(summary = "Paginated attendance history of the authenticated employee")
    public Page<AttendanceResponse> myHistory(@RequestParam(defaultValue = "0") int page,
                                              @RequestParam(defaultValue = "20") int size) {
        return attendanceService.history(currentEmployee.currentEmployeeId(), PageRequest.of(page, Math.min(size, 100)))
                .map(AttendanceResponse::from);
    }

    @GetMapping("/me/active")
    @Operation(summary = "Currently open attendance session of the authenticated employee, if any")
    public ResponseEntity<AttendanceResponse> active() {
        Attendance open = attendanceService.activeSession(currentEmployee.currentEmployeeId());
        return open == null ? ResponseEntity.noContent().build()
                : ResponseEntity.ok(AttendanceResponse.from(open));
    }

    @GetMapping("/team")
    @Operation(summary = "Team attendance for a date (managers only)")
    public List<AttendanceResponse> team(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        Long managerId = currentEmployee.currentEmployeeId();
        LocalDate effective = date != null ? date
                : attendanceService.todayFor(currentEmployee.requireCurrentEmployee());
        return attendanceService.teamAttendanceForDate(managerId, effective).stream()
                .map(AttendanceResponse::from)
                .toList();
    }
}
