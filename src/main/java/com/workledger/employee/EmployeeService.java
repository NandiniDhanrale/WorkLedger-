package com.workledger.employee;

import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.common.exception.ResourceNotFoundException;
import com.workledger.department.DepartmentRepository;
import com.workledger.employee.dto.EmployeeCreateRequest;
import com.workledger.employee.dto.EmployeeUpdateRequest;
import com.workledger.policy.WorkPolicyRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class EmployeeService {

    private final EmployeeRepository employeeRepository;
    private final DepartmentRepository departmentRepository;
    private final WorkPolicyRepository workPolicyRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;

    public EmployeeService(EmployeeRepository employeeRepository,
                           DepartmentRepository departmentRepository,
                           WorkPolicyRepository workPolicyRepository,
                           PasswordEncoder passwordEncoder,
                           AuditService auditService) {
        this.employeeRepository = employeeRepository;
        this.departmentRepository = departmentRepository;
        this.workPolicyRepository = workPolicyRepository;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
    }

    @Transactional
    public Employee create(EmployeeCreateRequest request, Long actorId) {
        if (employeeRepository.existsByEmployeeCode(request.employeeCode())) {
            throw new DuplicateResourceException("Employee code already in use");
        }
        String email = request.email().trim().toLowerCase();
        if (employeeRepository.existsByEmail(email)) {
            throw new DuplicateResourceException("Email address already in use");
        }

        Employee employee = new Employee();
        employee.setEmployeeCode(request.employeeCode());
        employee.setFirstName(request.firstName().trim());
        employee.setLastName(request.lastName().trim());
        employee.setEmail(email);
        employee.setPasswordHash(passwordEncoder.encode(request.password()));
        employee.setPhone(request.phone());
        employee.setJobTitle(request.jobTitle());
        employee.setRole(request.role());
        employee.setJoiningDate(request.joiningDate());
        employee.setActive(true);
        employee.setDepartment(resolveDepartment(request.departmentId()));
        employee.setWorkPolicy(resolvePolicy(request.workPolicyId()));
        if (request.managerId() != null) {
            employee.setManager(validateManager(request.managerId(), null));
        }

        Employee saved = employeeRepository.save(employee);
        auditService.record(actorId, "EMPLOYEE_CREATED", "EMPLOYEE", saved.getId(), null, null,
                "employeeCode=" + saved.getEmployeeCode() + "; role=" + saved.getRole());
        return saved;
    }

    @Transactional
    public Employee update(Long id, EmployeeUpdateRequest request, Long actorId) {
        Employee employee = getById(id);

        if (request.email() != null) {
            String email = request.email().trim().toLowerCase();
            if (!email.equals(employee.getEmail()) && employeeRepository.existsByEmail(email)) {
                throw new DuplicateResourceException("Email address already in use");
            }
            employee.setEmail(email);
        }
        if (request.firstName() != null) {
            employee.setFirstName(request.firstName().trim());
        }
        if (request.lastName() != null) {
            employee.setLastName(request.lastName().trim());
        }
        if (request.password() != null) {
            employee.setPasswordHash(passwordEncoder.encode(request.password()));
        }
        if (request.phone() != null) {
            employee.setPhone(request.phone());
        }
        if (request.jobTitle() != null) {
            employee.setJobTitle(request.jobTitle());
        }
        if (request.role() != null) {
            employee.setRole(request.role());
        }
        if (request.joiningDate() != null) {
            employee.setJoiningDate(request.joiningDate());
        }
        if (request.departmentId() != null) {
            employee.setDepartment(resolveDepartment(request.departmentId()));
        }
        if (request.workPolicyId() != null) {
            employee.setWorkPolicy(resolvePolicy(request.workPolicyId()));
        }
        if (request.managerId() != null) {
            employee.setManager(validateManager(request.managerId(), employee));
        }
        boolean deactivated = false;
        if (request.active() != null) {
            deactivated = employee.isActive() && !request.active();
            employee.setActive(request.active());
        }

        Employee saved = employeeRepository.save(employee);
        auditService.record(actorId, deactivated ? "EMPLOYEE_DEACTIVATED" : "EMPLOYEE_UPDATED",
                "EMPLOYEE", saved.getId(), null, null,
                "employeeCode=" + saved.getEmployeeCode());
        return saved;
    }

    @Transactional(readOnly = true)
    public Employee getById(Long id) {
        return employeeRepository.findDetailedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Employee not found"));
    }

    @Transactional(readOnly = true)
    public Page<Employee> search(String search, Long departmentId, EmployeeRole role, Pageable pageable) {
        String normalized = (search == null || search.isBlank()) ? null : search.trim();
        return employeeRepository.search(normalized, departmentId, role, pageable);
    }

    @Transactional(readOnly = true)
    public List<Employee> teamOf(Long managerId) {
        return employeeRepository.findByManagerId(managerId);
    }

    @Transactional(readOnly = true)
    public long countActive() {
        return employeeRepository.countByActiveTrue();
    }

    private com.workledger.department.Department resolveDepartment(Long departmentId) {
        if (departmentId == null) {
            return null;
        }
        return departmentRepository.findById(departmentId)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
    }

    private com.workledger.policy.WorkPolicy resolvePolicy(Long policyId) {
        if (policyId == null) {
            return null;
        }
        return workPolicyRepository.findById(policyId)
                .orElseThrow(() -> new ResourceNotFoundException("Work policy not found"));
    }

    /**
     * Validates a manager assignment: the manager must exist, be active, hold the
     * MANAGER role, not be the employee themselves, and not create a management cycle.
     */
    private Employee validateManager(Long managerId, Employee employee) {
        Employee manager = employeeRepository.findById(managerId)
                .orElseThrow(() -> new ResourceNotFoundException("Manager not found"));
        if (employee != null && manager.getId().equals(employee.getId())) {
            throw new BusinessRuleException("An employee cannot be their own manager");
        }
        if (!manager.isActive()) {
            throw new BusinessRuleException("Cannot assign an inactive employee as manager");
        }
        if (manager.getRole() != EmployeeRole.MANAGER) {
            throw new BusinessRuleException("The assigned manager must have the MANAGER role");
        }
        // Walk up the chain from the candidate manager; if we reach the employee,
        // the assignment would create a cyclic management relationship.
        if (employee != null) {
            Employee cursor = manager;
            int depth = 0;
            while (cursor.getManager() != null) {
                cursor = cursor.getManager();
                if (cursor.getId().equals(employee.getId())) {
                    throw new BusinessRuleException("Assignment would create a cyclic management relationship");
                }
                if (++depth > 1000) {
                    throw new BusinessRuleException("Management chain is too deep to validate");
                }
            }
        }
        return manager;
    }
}
