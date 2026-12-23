package com.workledger.employee;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface EmployeeRepository extends JpaRepository<Employee, Long>, EmployeeSearchRepository {

    Optional<Employee> findByEmail(String email);

    Optional<Employee> findByEmployeeCode(String employeeCode);

    @Query("""
            SELECT e FROM Employee e
            LEFT JOIN FETCH e.department
            LEFT JOIN FETCH e.manager
            LEFT JOIN FETCH e.workPolicy
            WHERE e.id = :id
            """)
    Optional<Employee> findDetailedById(@Param("id") Long id);

    @Query("""
            SELECT e FROM Employee e
            LEFT JOIN FETCH e.department
            LEFT JOIN FETCH e.manager
            LEFT JOIN FETCH e.workPolicy
            WHERE e.id IN :ids
            """)
    List<Employee> findDetailedByIds(@Param("ids") Collection<Long> ids);

    boolean existsByEmail(String email);

    boolean existsByEmployeeCode(String employeeCode);

    List<Employee> findByManagerId(Long managerId);

    long countByActiveTrue();

}
