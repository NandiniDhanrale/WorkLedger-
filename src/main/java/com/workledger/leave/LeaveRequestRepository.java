package com.workledger.leave;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {

    List<LeaveRequest> findByEmployeeIdOrderByCreatedAtDesc(Long employeeId);

    @Query("""
            SELECT l FROM LeaveRequest l
            JOIN FETCH l.employee
            LEFT JOIN FETCH l.reviewedBy
            WHERE l.employee.id = :employeeId
            ORDER BY l.createdAt DESC
            """)
    List<LeaveRequest> findDetailedByEmployee(@Param("employeeId") Long employeeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT l FROM LeaveRequest l WHERE l.id = :id")
    Optional<LeaveRequest> findByIdForUpdate(@Param("id") Long id);

    /** Overlapping pending or approved requests for the same employee. */
    @Query("""
            SELECT l FROM LeaveRequest l
            WHERE l.employee.id = :employeeId
              AND l.status IN (com.workledger.leave.LeaveStatus.PENDING, com.workledger.leave.LeaveStatus.APPROVED)
              AND l.startDate <= :endDate AND l.endDate >= :startDate
            """)
    List<LeaveRequest> findOverlapping(@Param("employeeId") Long employeeId,
                                       @Param("startDate") LocalDate startDate,
                                       @Param("endDate") LocalDate endDate);

    @Query("""
            SELECT l FROM LeaveRequest l
            JOIN FETCH l.employee e
            LEFT JOIN FETCH l.reviewedBy
            WHERE e.manager.id = :managerId AND l.status = :status
            ORDER BY l.createdAt ASC
            """)
    List<LeaveRequest> findByTeamAndStatus(@Param("managerId") Long managerId,
                                           @Param("status") LeaveStatus status);

    @Query("""
            SELECT l FROM LeaveRequest l
            JOIN FETCH l.employee e
            LEFT JOIN FETCH l.reviewedBy
            WHERE e.manager.id = :managerId
            ORDER BY l.createdAt DESC
            """)
    List<LeaveRequest> findTeamRequests(@Param("managerId") Long managerId);

    @Query("SELECT COUNT(l) FROM LeaveRequest l WHERE l.status = :status")
    long countByStatus(@Param("status") LeaveStatus status);

    @Query("""
            SELECT l.leaveType, SUM(l.requestedDays)
            FROM LeaveRequest l
            WHERE l.status = com.workledger.leave.LeaveStatus.APPROVED
              AND year(l.startDate) = :year
            GROUP BY l.leaveType
            """)
    List<Object[]> approvedDaysByTypeForYear(@Param("year") int year);
}
