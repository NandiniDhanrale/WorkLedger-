package com.workledger.reporting.dto;

public record MonthlyReportRow(
        Long employeeId,
        String employeeCode,
        String employeeName,
        String departmentName,
        long totalWorkedMinutes,
        long regularMinutes,
        long overtimeMinutes
) {
}
