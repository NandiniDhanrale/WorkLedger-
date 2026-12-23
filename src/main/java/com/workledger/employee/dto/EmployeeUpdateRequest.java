package com.workledger.employee.dto;

import com.workledger.employee.EmployeeRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/** All fields optional; only non-null values are applied. */
public record EmployeeUpdateRequest(
        @Size(max = 80) String firstName,
        @Size(max = 80) String lastName,
        @Email @Size(max = 255) String email,
        @Size(min = 10, max = 72) String password,
        @Size(max = 32) String phone,
        @Size(max = 120) String jobTitle,
        Long departmentId,
        Long managerId,
        Long workPolicyId,
        EmployeeRole role,
        LocalDate joiningDate,
        Boolean active
) {
}
