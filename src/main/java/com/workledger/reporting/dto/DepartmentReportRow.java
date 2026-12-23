package com.workledger.reporting.dto;

public record DepartmentReportRow(
        Long departmentId,
        String departmentName,
        long employeeCount,
        long totalWorkedMinutes,
        long regularMinutes,
        long overtimeMinutes
) {
}
