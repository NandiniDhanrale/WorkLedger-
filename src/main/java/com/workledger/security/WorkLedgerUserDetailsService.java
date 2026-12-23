package com.workledger.security;

import com.workledger.employee.EmployeeRepository;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class WorkLedgerUserDetailsService implements UserDetailsService {

    private final EmployeeRepository employeeRepository;

    public WorkLedgerUserDetailsService(EmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        var employee = employeeRepository.findByEmail(username.trim().toLowerCase())
                .orElseThrow(() -> new UsernameNotFoundException("No account for the given email"));
        // Inactive employees cannot authenticate: isEnabled() is false and Spring
        // Security rejects the login with a DisabledException.
        return new WorkLedgerUserDetails(employee);
    }
}
