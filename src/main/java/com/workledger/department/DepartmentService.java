package com.workledger.department;

import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.common.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class DepartmentService {

    private final DepartmentRepository departmentRepository;

    public DepartmentService(DepartmentRepository departmentRepository) {
        this.departmentRepository = departmentRepository;
    }

    @Transactional
    public Department create(String name, String description) {
        if (departmentRepository.existsByName(name.trim())) {
            throw new DuplicateResourceException("Department name already in use");
        }
        Department department = new Department();
        department.setName(name.trim());
        department.setDescription(description);
        return departmentRepository.save(department);
    }

    @Transactional
    public Department update(Long id, String name, String description) {
        Department department = getById(id);
        if (!name.trim().equals(department.getName()) && departmentRepository.existsByName(name.trim())) {
            throw new DuplicateResourceException("Department name already in use");
        }
        department.setName(name.trim());
        department.setDescription(description);
        return departmentRepository.save(department);
    }

    @Transactional(readOnly = true)
    public Department getById(Long id) {
        return departmentRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Department not found"));
    }

    @Transactional(readOnly = true)
    public List<Department> listAll() {
        return departmentRepository.findAll();
    }
}
