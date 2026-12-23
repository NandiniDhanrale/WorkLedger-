package com.workledger.attendance;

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

public interface AttendanceRepository extends JpaRepository<Attendance, Long> {

    @Query("SELECT a FROM Attendance a JOIN FETCH a.employee WHERE a.employee.id = :employeeId AND a.clockOutAt IS NULL")
    Optional<Attendance> findOpenSession(@Param("employeeId") Long employeeId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM Attendance a WHERE a.employee.id = :employeeId AND a.clockOutAt IS NULL")
    Optional<Attendance> findOpenSessionForUpdate(@Param("employeeId") Long employeeId);

    List<Attendance> findByEmployeeIdAndWorkDateOrderByClockInAt(Long employeeId, LocalDate workDate);

    List<Attendance> findByEmployeeIdAndWorkDateBetweenOrderByWorkDateAscClockInAtAsc(
            Long employeeId, LocalDate from, LocalDate to);

    @Query("SELECT a FROM Attendance a JOIN FETCH a.employee WHERE a.employee.id = :employeeId "
            + "ORDER BY a.workDate DESC, a.clockInAt DESC")
    Page<Attendance> findHistoryWithEmployee(@Param("employeeId") Long employeeId, Pageable pageable);

    Page<Attendance> findByEmployeeIdOrderByWorkDateDescClockInAtDesc(Long employeeId, Pageable pageable);

    List<Attendance> findByWorkDateBetween(LocalDate from, LocalDate to);

    @Query("SELECT a FROM Attendance a JOIN FETCH a.employee WHERE a.employee.manager.id = :managerId AND a.workDate = :workDate")
    List<Attendance> findTeamAttendanceForDate(@Param("managerId") Long managerId,
                                               @Param("workDate") LocalDate workDate);

    @Query("SELECT COUNT(DISTINCT a.employee.id) FROM Attendance a WHERE a.clockOutAt IS NULL")
    long countEmployeesCurrentlyClockedIn();

    @Query("""
            SELECT a.employee.id, a.employee.firstName, a.employee.lastName,
                   SUM(a.totalWorkedMinutes), SUM(a.overtimeMinutes)
            FROM Attendance a
            WHERE a.employee.manager.id = :managerId
              AND a.workDate BETWEEN :from AND :to
              AND a.status = com.workledger.attendance.AttendanceStatus.COMPLETED
            GROUP BY a.employee.id, a.employee.firstName, a.employee.lastName
            ORDER BY a.employee.lastName
            """)
    List<Object[]> teamTotalsForRange(@Param("managerId") Long managerId,
                                      @Param("from") LocalDate from,
                                      @Param("to") LocalDate to);

    @Query("""
            SELECT a.workDate, SUM(a.totalWorkedMinutes), SUM(a.overtimeMinutes)
            FROM Attendance a
            WHERE a.workDate BETWEEN :from AND :to
              AND a.status = com.workledger.attendance.AttendanceStatus.COMPLETED
            GROUP BY a.workDate
            ORDER BY a.workDate
            """)
    List<Object[]> dailyTotalsForRange(@Param("from") LocalDate from, @Param("to") LocalDate to);

    @Query("SELECT a FROM Attendance a JOIN FETCH a.employee WHERE a.clockOutAt IS NULL AND a.workDate < :today")
    List<Attendance> findStaleOpenSessions(@Param("today") LocalDate today);

    boolean existsByEmployeeIdAndWorkDateBetweenAndStatus(
            Long employeeId, LocalDate from, LocalDate to, AttendanceStatus status);
}
