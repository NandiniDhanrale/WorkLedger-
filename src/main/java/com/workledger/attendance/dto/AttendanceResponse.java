package com.workledger.attendance.dto;

import com.workledger.attendance.Attendance;
import com.workledger.attendance.AttendanceStatus;

import java.time.Instant;
import java.time.LocalDate;

public record AttendanceResponse(
        Long id,
        Long employeeId,
        String employeeName,
        LocalDate workDate,
        Instant clockInAt,
        Instant clockOutAt,
        int unpaidBreakMinutes,
        Integer totalWorkedMinutes,
        Integer regularMinutes,
        Integer overtimeMinutes,
        AttendanceStatus status
) {
    public static AttendanceResponse from(Attendance a) {
        return new AttendanceResponse(
                a.getId(),
                a.getEmployee().getId(),
                a.getEmployee().getFullName(),
                a.getWorkDate(),
                a.getClockInAt(),
                a.getClockOutAt(),
                a.getUnpaidBreakMinutes(),
                a.getTotalWorkedMinutes(),
                a.getRegularMinutes(),
                a.getOvertimeMinutes(),
                a.getStatus());
    }
}
