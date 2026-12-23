package com.workledger.security;

import com.workledger.employee.Employee;
import com.workledger.employee.EmployeeRole;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import java.util.Collection;
import java.util.List;

public class WorkLedgerUserDetails implements UserDetails {

    private final Long employeeId;
    private final String email;
    private final String passwordHash;
    private final String fullName;
    private final EmployeeRole role;
    private final boolean active;

    public WorkLedgerUserDetails(Employee employee) {
        this.employeeId = employee.getId();
        this.email = employee.getEmail();
        this.passwordHash = employee.getPasswordHash();
        this.fullName = employee.getFullName();
        this.role = employee.getRole();
        this.active = employee.isActive();
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public String getFullName() {
        return fullName;
    }

    public EmployeeRole getRole() {
        return role;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return List.of(new SimpleGrantedAuthority("ROLE_" + role.name()));
    }

    @Override
    public String getPassword() {
        return passwordHash;
    }

    @Override
    public String getUsername() {
        return email;
    }

    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    @Override
    public boolean isEnabled() {
        return active;
    }
}
