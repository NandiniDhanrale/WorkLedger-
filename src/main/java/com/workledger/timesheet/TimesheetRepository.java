package com.workledger.timesheet;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface TimesheetRepository extends JpaRepository<Timesheet, Long> {

    Optional<Timesheet> findByEmployeeIdAndWeekStartDate(Long employeeId, LocalDate weekStartDate);

    boolean existsByEmployeeIdAndWeekStartDate(Long employeeId, LocalDate weekStartDate);

    List<Timesheet> findByEmployeeIdOrderByWeekStartDateDesc(Long employeeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT t FROM Timesheet t WHERE t.id = :id")
    Optional<Timesheet> findByIdForUpdate(@Param("id") Long id);

    @Query("""
            SELECT DISTINCT t FROM Timesheet t
            LEFT JOIN FETCH t.entries
            JOIN FETCH t.employee
            LEFT JOIN FETCH t.reviewedBy
            WHERE t.id = :id
            """)
    Optional<Timesheet> findDetailedById(@Param("id") Long id);

    @Query("""
            SELECT DISTINCT t FROM Timesheet t
            LEFT JOIN FETCH t.entries
            JOIN FETCH t.employee
            LEFT JOIN FETCH t.reviewedBy
            WHERE t.employee.id = :employeeId
            ORDER BY t.weekStartDate DESC
            """)
    List<Timesheet> findDetailedByEmployee(@Param("employeeId") Long employeeId);

    @Query("""
            SELECT DISTINCT t FROM Timesheet t
            LEFT JOIN FETCH t.entries
            JOIN FETCH t.employee e
            LEFT JOIN FETCH t.reviewedBy
            WHERE e.manager.id = :managerId AND t.status = :status
            ORDER BY t.submittedAt ASC
            """)
    List<Timesheet> findByTeamAndStatus(@Param("managerId") Long managerId,
                                        @Param("status") TimesheetStatus status);

    @Query("SELECT t FROM Timesheet t JOIN FETCH t.employee WHERE t.status = :status ORDER BY t.weekStartDate DESC")
    Page<Timesheet> findByStatusWithEmployee(@Param("status") TimesheetStatus status, Pageable pageable);

    @Query("SELECT COUNT(t) FROM Timesheet t WHERE t.status = :status")
    long countByStatus(@Param("status") TimesheetStatus status);
}
