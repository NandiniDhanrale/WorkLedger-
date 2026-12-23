package com.workledger.employee.dto;

import com.workledger.employee.EmployeeRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record EmployeeCreateRequest(
        @NotBlank @Size(max = 20) @Pattern(regexp = "^[A-Za-z0-9-]+$", message = "letters, digits and hyphens only")
        String employeeCode,
        @NotBlank @Size(max = 80) String firstName,
        @NotBlank @Size(max = 80) String lastName,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(min = 10, max = 72) String password,
        @Size(max = 32) String phone,
        @Size(max = 120) String jobTitle,
        Long departmentId,
        Long managerId,
        Long workPolicyId,
        @NotNull EmployeeRole role,
        @NotNull LocalDate joiningDate
) {
}
