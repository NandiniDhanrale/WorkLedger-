package com.workledger.leave;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface LeaveBalanceRepository extends JpaRepository<LeaveBalance, Long> {

    Optional<LeaveBalance> findByEmployeeIdAndLeaveTypeAndBalanceYear(
            Long employeeId, LeaveType leaveType, int balanceYear);

    /** Row-level lock used when deducting balances so concurrent approvals serialize. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM LeaveBalance b
            WHERE b.employee.id = :employeeId AND b.leaveType = :leaveType AND b.balanceYear = :balanceYear
            """)
    Optional<LeaveBalance> findForUpdate(@Param("employeeId") Long employeeId,
                                         @Param("leaveType") LeaveType leaveType,
                                         @Param("balanceYear") int balanceYear);

    List<LeaveBalance> findByEmployeeIdAndBalanceYear(Long employeeId, int balanceYear);
}
