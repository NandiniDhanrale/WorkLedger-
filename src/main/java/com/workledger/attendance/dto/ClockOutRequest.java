package com.workledger.attendance.dto;

import jakarta.validation.constraints.Min;

public record ClockOutRequest(
        @Min(0) Integer unpaidBreakMinutes
) {
}
