package com.workledger.employee.dto;

import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRole;

import java.time.Instant;
import java.time.LocalDate;

/** Safe API projection of an employee — never includes the password hash. */
public record EmployeeResponse(
        Long id,
        String employeeCode,
        String firstName,
        String lastName,
        String email,
        String phone,
        String jobTitle,
        Long departmentId,
        String departmentName,
        Long managerId,
        String managerName,
        Long workPolicyId,
        String workPolicyName,
        EmployeeRole role,
        LocalDate joiningDate,
        boolean active,
        Instant createdAt,
        Instant updatedAt
) {
    public static EmployeeResponse from(Employee e) {
        return new EmployeeResponse(
                e.getId(),
                e.getEmployeeCode(),
                e.getFirstName(),
                e.getLastName(),
                e.getEmail(),
                e.getPhone(),
                e.getJobTitle(),
                e.getDepartment() != null ? e.getDepartment().getId() : null,
                e.getDepartment() != null ? e.getDepartment().getName() : null,
                e.getManager() != null ? e.getManager().getId() : null,
                e.getManager() != null ? e.getManager().getFullName() : null,
                e.getWorkPolicy() != null ? e.getWorkPolicy().getId() : null,
                e.getWorkPolicy() != null ? e.getWorkPolicy().getName() : null,
                e.getRole(),
                e.getJoiningDate(),
                e.isActive(),
                e.getCreatedAt(),
                e.getUpdatedAt());
    }
}
