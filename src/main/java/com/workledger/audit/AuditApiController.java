package com.workledger.audit;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/audit-logs")
@Tag(name = "Audit")
public class AuditApiController {

    private final AuditService auditService;

    public AuditApiController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping
    @Operation(summary = "Organization-wide audit log with filtering and pagination (admin only)")
    public Page<AuditLog> search(@RequestParam(required = false) String entityType,
                                 @RequestParam(required = false) Long actorId,
                                 @RequestParam(defaultValue = "0") int page,
                                 @RequestParam(defaultValue = "25") int size) {
        return auditService.search(entityType, actorId, PageRequest.of(page, Math.min(size, 100)));
    }
}
