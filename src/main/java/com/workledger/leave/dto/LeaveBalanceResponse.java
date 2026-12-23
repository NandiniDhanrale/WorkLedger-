package com.workledger.leave.dto;

import com.workledger.leave.LeaveBalance;
import com.workledger.leave.LeaveType;

public record LeaveBalanceResponse(
        LeaveType leaveType,
        int balanceYear,
        int totalDays,
        int usedDays,
        int remainingDays
) {
    public static LeaveBalanceResponse from(LeaveBalance b) {
        return new LeaveBalanceResponse(
                b.getLeaveType(), b.getBalanceYear(), b.getTotalDays(),
                b.getUsedDays(), b.getRemainingDays());
    }
}
