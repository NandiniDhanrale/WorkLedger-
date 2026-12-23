package com.workledger.employee;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.HashMap;
import java.util.Map;

/**
 * Dynamic employee search. Filters are only added to the query when present,
 * which avoids the null-parameter type-inference problems of the single
 * null-tolerant JPQL query and keeps associations fetch-joined so DTO mapping
 * works with open-in-view disabled.
 */
public class EmployeeSearchRepositoryImpl implements EmployeeSearchRepository {

    private static final Map<String, String> SORTABLE_COLUMNS = Map.of(
            "lastName", "e.lastName",
            "firstName", "e.firstName",
            "employeeCode", "e.employeeCode",
            "email", "e.email",
            "joiningDate", "e.joiningDate");

    @PersistenceContext
    private EntityManager entityManager;

    @Override
    public Page<Employee> search(String search, Long departmentId, EmployeeRole role, Pageable pageable) {
        StringBuilder where = new StringBuilder();
        Map<String, Object> params = new HashMap<>();
        if (search != null && !search.isBlank()) {
            where.append(" AND (LOWER(e.firstName) LIKE :pattern"
                    + " OR LOWER(e.lastName) LIKE :pattern"
                    + " OR LOWER(e.employeeCode) LIKE :pattern)");
            params.put("pattern", "%" + search.trim().toLowerCase() + "%");
        }
        if (departmentId != null) {
            where.append(" AND e.department.id = :departmentId");
            params.put("departmentId", departmentId);
        }
        if (role != null) {
            where.append(" AND e.role = :role");
            params.put("role", role);
        }

        String orderBy = buildOrderBy(pageable.getSort());

        String selectJpql = "SELECT e FROM Employee e"
                + " LEFT JOIN FETCH e.department"
                + " LEFT JOIN FETCH e.manager"
                + " LEFT JOIN FETCH e.workPolicy"
                + " WHERE 1 = 1" + where + orderBy;
        String countJpql = "SELECT COUNT(e) FROM Employee e WHERE 1 = 1" + where;

        TypedQuery<Employee> query = entityManager.createQuery(selectJpql, Employee.class);
        TypedQuery<Long> countQuery = entityManager.createQuery(countJpql, Long.class);
        params.forEach((name, value) -> {
            query.setParameter(name, value);
            countQuery.setParameter(name, value);
        });
        query.setFirstResult((int) pageable.getOffset());
        query.setMaxResults(pageable.getPageSize());

        return new PageImpl<>(query.getResultList(), pageable, countQuery.getSingleResult());
    }

    private String buildOrderBy(Sort sort) {
        for (Sort.Order order : sort) {
            String column = SORTABLE_COLUMNS.get(order.getProperty());
            if (column != null) {
                return " ORDER BY " + column + (order.isDescending() ? " DESC" : " ASC") + ", e.firstName ASC";
            }
        }
        return " ORDER BY e.lastName ASC, e.firstName ASC";
    }
}
