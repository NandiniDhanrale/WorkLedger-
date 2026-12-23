package com.workledger.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Append-only audit logging. {@code record} participates in the caller's
 * transaction so the audit event commits or rolls back with the business action.
 */
@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;

    public AuditService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(Long actorEmployeeId, String action, String entityType, Long entityId,
                       String previousStatus, String newStatus, String metadata) {
        AuditLog log = new AuditLog();
        log.setActorEmployeeId(actorEmployeeId);
        log.setAction(action);
        log.setEntityType(entityType);
        log.setEntityId(entityId);
        log.setPreviousStatus(previousStatus);
        log.setNewStatus(newStatus);
        if (metadata != null && metadata.length() > 2000) {
            metadata = metadata.substring(0, 2000);
        }
        log.setMetadata(metadata);
        auditLogRepository.save(log);
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> search(String entityType, Long actorId, Pageable pageable) {
        return auditLogRepository.search(emptyToNull(entityType), actorId, pageable);
    }

    @Transactional(readOnly = true)
    public List<AuditLog> recent() {
        return auditLogRepository.findTop10ByOrderByEventAtDesc();
    }

    private String emptyToNull(String value) {
        return (value == null || value.isBlank()) ? null : value;
    }
}
