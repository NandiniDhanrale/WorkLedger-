package com.workledger.employee;

import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.department.DepartmentRepository;
import com.workledger.employee.dto.EmployeeCreateRequest;
import com.workledger.employee.dto.EmployeeUpdateRequest;
import com.workledger.policy.WorkPolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.LocalDate;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeServiceTest {

    @Mock
    private EmployeeRepository employeeRepository;
    @Mock
    private DepartmentRepository departmentRepository;
    @Mock
    private WorkPolicyRepository workPolicyRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuditService auditService;

    private EmployeeService service;

    @BeforeEach
    void setUp() {
        service = new EmployeeService(employeeRepository, departmentRepository,
                workPolicyRepository, passwordEncoder, auditService);
        lenient().when(passwordEncoder.encode(anyString())).thenReturn("$2a$hashed");
        lenient().when(employeeRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
    }

    private EmployeeCreateRequest createRequest() {
        return new EmployeeCreateRequest("EMP-1", "Priya", "Nair", "Priya.Nair@WorkLedger.demo",
                "EmployeePassw0rd!", null, "Engineer", null, null, null,
                EmployeeRole.EMPLOYEE, LocalDate.of(2025, 6, 1));
    }

    @Test
    void createNormalizesEmailToLowercase() {
        Employee saved = service.create(createRequest(), 1L);
        assertThat(saved.getEmail()).isEqualTo("priya.nair@workledger.demo");
        assertThat(saved.getPasswordHash()).isEqualTo("$2a$hashed");
        verify(auditService).record(any(), org.mockito.ArgumentMatchers.eq("EMPLOYEE_CREATED"),
                any(), any(), any(), any(), any());
    }

    @Test
    void createRejectsDuplicateEmployeeCode() {
        when(employeeRepository.existsByEmployeeCode("EMP-1")).thenReturn(true);
        assertThatThrownBy(() -> service.create(createRequest(), 1L))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Employee code");
    }

    @Test
    void createRejectsDuplicateEmail() {
        when(employeeRepository.existsByEmail("priya.nair@workledger.demo")).thenReturn(true);
        assertThatThrownBy(() -> service.create(createRequest(), 1L))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessageContaining("Email");
    }

    @Test
    void managerMustHaveManagerRole() {
        Employee notManager = mock(Employee.class);
        lenient().when(notManager.getId()).thenReturn(50L);
        when(notManager.isActive()).thenReturn(true);
        when(notManager.getRole()).thenReturn(EmployeeRole.EMPLOYEE);
        when(employeeRepository.findById(50L)).thenReturn(Optional.of(notManager));

        EmployeeCreateRequest request = new EmployeeCreateRequest("EMP-1", "Priya", "Nair",
                "p@w.demo", "EmployeePassw0rd!", null, null, null, 50L, null,
                EmployeeRole.EMPLOYEE, LocalDate.now());

        assertThatThrownBy(() -> service.create(request, 1L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("MANAGER role");
    }

    @Test
    void inactiveManagerRejected() {
        Employee inactive = mock(Employee.class);
        lenient().when(inactive.getId()).thenReturn(50L);
        when(inactive.isActive()).thenReturn(false);
        when(employeeRepository.findById(50L)).thenReturn(Optional.of(inactive));

        EmployeeCreateRequest request = new EmployeeCreateRequest("EMP-1", "Priya", "Nair",
                "p@w.demo", "EmployeePassw0rd!", null, null, null, 50L, null,
                EmployeeRole.EMPLOYEE, LocalDate.now());

        assertThatThrownBy(() -> service.create(request, 1L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("inactive");
    }

    @Test
    void updateCannotAssignSelfAsManager() {
        Employee employee = mock(Employee.class);
        when(employee.getId()).thenReturn(10L);
        when(employeeRepository.findDetailedById(10L)).thenReturn(Optional.of(employee));
        when(employeeRepository.findById(10L)).thenReturn(Optional.of(employee));

        EmployeeUpdateRequest request = new EmployeeUpdateRequest(null, null, null, null, null,
                null, null, 10L, null, null, null, null);

        assertThatThrownBy(() -> service.update(10L, request, 1L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("own manager");
    }

    @Test
    void updateDetectsManagementCycle() {
        // employee(10) <- manager(20) chain: 20's manager is 10. Assigning 20 as
        // 10's manager would close a cycle.
        Employee employee = mock(Employee.class);
        when(employee.getId()).thenReturn(10L);

        Employee candidate = mock(Employee.class);
        when(candidate.getId()).thenReturn(20L);
        when(candidate.isActive()).thenReturn(true);
        when(candidate.getRole()).thenReturn(EmployeeRole.MANAGER);
        when(candidate.getManager()).thenReturn(employee); // candidate already reports to employee

        when(employeeRepository.findDetailedById(10L)).thenReturn(Optional.of(employee));
        when(employeeRepository.findById(20L)).thenReturn(Optional.of(candidate));

        EmployeeUpdateRequest request = new EmployeeUpdateRequest(null, null, null, null, null,
                null, null, 20L, null, null, null, null);

        assertThatThrownBy(() -> service.update(10L, request, 1L))
                .isInstanceOf(BusinessRuleException.class)
                .hasMessageContaining("cyclic");
    }

    @Test
    void deactivationWritesAuditRecord() {
        Employee employee = mock(Employee.class);
        when(employee.getId()).thenReturn(10L);
        when(employee.isActive()).thenReturn(true);
        when(employeeRepository.findDetailedById(10L)).thenReturn(Optional.of(employee));

        EmployeeUpdateRequest request = new EmployeeUpdateRequest(null, null, null, null, null,
                null, null, null, null, null, null, false);

        service.update(10L, request, 1L);

        verify(employee).setActive(false);
        verify(auditService).record(any(), org.mockito.ArgumentMatchers.eq("EMPLOYEE_DEACTIVATED"),
                any(), any(), any(), any(), any());
    }
}
