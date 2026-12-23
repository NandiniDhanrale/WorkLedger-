package com.workledger.employee;

import com.workledger.employee.dto.EmployeeCreateRequest;
import com.workledger.employee.dto.EmployeeResponse;
import com.workledger.employee.dto.EmployeeUpdateRequest;
import com.workledger.security.CurrentEmployeeProvider;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/employees")
@Tag(name = "Employees")
public class EmployeeApiController {

    private final EmployeeService employeeService;
    private final CurrentEmployeeProvider currentEmployee;

    public EmployeeApiController(EmployeeService employeeService, CurrentEmployeeProvider currentEmployee) {
        this.employeeService = employeeService;
        this.currentEmployee = currentEmployee;
    }

    @GetMapping("/me")
    @Operation(summary = "Profile of the authenticated employee")
    public EmployeeResponse me() {
        return EmployeeResponse.from(currentEmployee.requireCurrentEmployee());
    }

    @GetMapping
    @Operation(summary = "Search employees (admin only)")
    public Page<EmployeeResponse> search(@RequestParam(required = false) String search,
                                         @RequestParam(required = false) Long departmentId,
                                         @RequestParam(required = false) EmployeeRole role,
                                         @RequestParam(defaultValue = "0") int page,
                                         @RequestParam(defaultValue = "20") int size,
                                         @RequestParam(defaultValue = "lastName") String sort) {
        Sort sortSpec = Sort.by(sort).ascending();
        return employeeService.search(search, departmentId, role,
                PageRequest.of(page, Math.min(size, 100), sortSpec))
                .map(EmployeeResponse::from);
    }

    @PostMapping
    @Operation(summary = "Create an employee account (admin only)")
    public ResponseEntity<EmployeeResponse> create(@Valid @RequestBody EmployeeCreateRequest request) {
        Employee created = employeeService.create(request, currentEmployee.currentEmployeeId());
        return ResponseEntity.status(HttpStatus.CREATED).body(EmployeeResponse.from(created));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Employee detail (admin, or the employee themselves)")
    public EmployeeResponse detail(@PathVariable Long id) {
        Employee requestor = currentEmployee.requireCurrentEmployee();
        if (!requestor.getId().equals(id) && requestor.getRole() != EmployeeRole.ADMIN) {
            throw new AccessDeniedException("You cannot view another employee's record");
        }
        return EmployeeResponse.from(employeeService.getById(id));
    }

    @PatchMapping("/{id}")
    @Operation(summary = "Update an employee account (admin only)")
    public EmployeeResponse update(@PathVariable Long id, @Valid @RequestBody EmployeeUpdateRequest request) {
        return EmployeeResponse.from(employeeService.update(id, request, currentEmployee.currentEmployeeId()));
    }
}
