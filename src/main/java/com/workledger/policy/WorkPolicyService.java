package com.workledger.policy;

import com.workledger.audit.AuditService;
import com.workledger.common.exception.BusinessRuleException;
import com.workledger.common.exception.DuplicateResourceException;
import com.workledger.common.exception.ResourceNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.ZoneId;
import java.util.List;

@Service
public class WorkPolicyService {

    private final WorkPolicyRepository workPolicyRepository;
    private final AuditService auditService;

    public WorkPolicyService(WorkPolicyRepository workPolicyRepository, AuditService auditService) {
        this.workPolicyRepository = workPolicyRepository;
        this.auditService = auditService;
    }

    @Transactional
    public WorkPolicy create(WorkPolicy input, Long actorId) {
        validate(input);
        if (workPolicyRepository.existsByName(input.getName().trim())) {
            throw new DuplicateResourceException("Policy name already in use");
        }
        input.setName(input.getName().trim());
        WorkPolicy saved = workPolicyRepository.save(input);
        auditService.record(actorId, "POLICY_CREATED", "WORK_POLICY", saved.getId(), null, null,
                "name=" + saved.getName());
        return saved;
    }

    @Transactional
    public WorkPolicy update(Long id, WorkPolicy input, Long actorId) {
        WorkPolicy policy = getById(id);
        validate(input);
        if (!input.getName().trim().equals(policy.getName())
                && workPolicyRepository.existsByName(input.getName().trim())) {
            throw new DuplicateResourceException("Policy name already in use");
        }
        policy.setName(input.getName().trim());
        policy.setTimezone(input.getTimezone());
        policy.setStandardDailyMinutes(input.getStandardDailyMinutes());
        policy.setOvertimeThresholdMinutes(input.getOvertimeThresholdMinutes());
        policy.setStandardWeeklyDays(input.getStandardWeeklyDays());
        policy.setDefaultUnpaidBreakMinutes(input.getDefaultUnpaidBreakMinutes());
        WorkPolicy saved = workPolicyRepository.save(policy);
        auditService.record(actorId, "POLICY_UPDATED", "WORK_POLICY", saved.getId(), null, null,
                "name=" + saved.getName());
        return saved;
    }

    @Transactional(readOnly = true)
    public WorkPolicy getById(Long id) {
        return workPolicyRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Work policy not found"));
    }

    @Transactional(readOnly = true)
    public List<WorkPolicy> listAll() {
        return workPolicyRepository.findAll();
    }

    private void validate(WorkPolicy policy) {
        try {
            ZoneId.of(policy.getTimezone());
        } catch (Exception ex) {
            throw new BusinessRuleException("Timezone must be a valid IANA identifier (e.g. Asia/Kolkata)");
        }
        if (policy.getStandardDailyMinutes() <= 0) {
            throw new BusinessRuleException("Standard daily minutes must be positive");
        }
        if (policy.getOvertimeThresholdMinutes() < 0) {
            throw new BusinessRuleException("Overtime threshold cannot be negative");
        }
        if (policy.getStandardWeeklyDays() < 1 || policy.getStandardWeeklyDays() > 7) {
            throw new BusinessRuleException("Standard weekly days must be between 1 and 7");
        }
        if (policy.getDefaultUnpaidBreakMinutes() < 0) {
            throw new BusinessRuleException("Default unpaid break cannot be negative");
        }
    }
}
