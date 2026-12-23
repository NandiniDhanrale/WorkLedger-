package com.workledger.timesheet.dto;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record TimesheetCreateRequest(
        @NotNull LocalDate weekStartDate
) {
}
