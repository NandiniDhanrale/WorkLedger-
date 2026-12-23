package com.workledger.employee;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

/** Custom search fragment implemented with dynamic JPQL (see EmployeeSearchRepositoryImpl). */
public interface EmployeeSearchRepository {

    Page<Employee> search(String search, Long departmentId, EmployeeRole role, Pageable pageable);
}
