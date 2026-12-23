package com.workledger.timesheet.dto;

import com.workledger.timesheet.Timesheet;
import com.workledger.timesheet.TimesheetEntry;
import com.workledger.timesheet.TimesheetStatus;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public record TimesheetResponse(
        Long id,
        Long employeeId,
        String employeeName,
        LocalDate weekStartDate,
        LocalDate weekEndDate,
        int totalWorkedMinutes,
        int regularMinutes,
        int overtimeMinutes,
        TimesheetStatus status,
        Instant submittedAt,
        Instant reviewedAt,
        String reviewedByName,
        String rejectionReason,
        List<EntryDto> entries
) {
    public record EntryDto(LocalDate workDate, int totalWorkedMinutes, int regularMinutes, int overtimeMinutes) {
    }

    public static TimesheetResponse from(Timesheet t) {
        List<EntryDto> entries = t.getEntries().stream()
                .sorted(java.util.Comparator.comparing(TimesheetEntry::getWorkDate))
                .map(e -> new EntryDto(e.getWorkDate(), e.getTotalWorkedMinutes(),
                        e.getRegularMinutes(), e.getOvertimeMinutes()))
                .toList();
        return new TimesheetResponse(
                t.getId(),
                t.getEmployee().getId(),
                t.getEmployee().getFullName(),
                t.getWeekStartDate(),
                t.getWeekEndDate(),
                t.getTotalWorkedMinutes(),
                t.getRegularMinutes(),
                t.getOvertimeMinutes(),
                t.getStatus(),
                t.getSubmittedAt(),
                t.getReviewedAt(),
                t.getReviewedBy() != null ? t.getReviewedBy().getFullName() : null,
                t.getRejectionReason(),
                entries);
    }
}
