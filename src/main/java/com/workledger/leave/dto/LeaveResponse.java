package com.workledger.leave.dto;

import com.workledger.leave.LeaveRequest;
import com.workledger.leave.LeaveStatus;
import com.workledger.leave.LeaveType;

import java.time.Instant;
import java.time.LocalDate;

public record LeaveResponse(
        Long id,
        Long employeeId,
        String employeeName,
        LeaveType leaveType,
        LocalDate startDate,
        LocalDate endDate,
        int requestedDays,
        String reason,
        LeaveStatus status,
        String reviewedByName,
        Instant reviewedAt,
        String rejectionReason,
        Instant createdAt
) {
    public static LeaveResponse from(LeaveRequest r) {
        return new LeaveResponse(
                r.getId(),
                r.getEmployee().getId(),
                r.getEmployee().getFullName(),
                r.getLeaveType(),
                r.getStartDate(),
                r.getEndDate(),
                r.getRequestedDays(),
                r.getReason(),
                r.getStatus(),
                r.getReviewedBy() != null ? r.getReviewedBy().getFullName() : null,
                r.getReviewedAt(),
                r.getRejectionReason(),
                r.getCreatedAt());
    }
}
