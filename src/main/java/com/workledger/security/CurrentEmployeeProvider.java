package com.workledger.security;

import com.workledger.common.exception.ResourceNotFoundException;
import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRepository;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Resolves the authenticated employee entity from the security context. */
@Component
public class CurrentEmployeeProvider {

    private final EmployeeRepository employeeRepository;

    public CurrentEmployeeProvider(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    public Long currentEmployeeId() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof WorkLedgerUserDetails details) {
            return details.getEmployeeId();
        }
        throw new ResourceNotFoundException("No authenticated employee");
    }

    @Transactional(propagation = Propagation.REQUIRED, readOnly = true)
    public Employee requireCurrentEmployee() {
        return employeeRepository.findDetailedById(currentEmployeeId())
                .orElseThrow(() -> new ResourceNotFoundException("Employee account not found"));
    }
}
