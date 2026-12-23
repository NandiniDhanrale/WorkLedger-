package com.workledger.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    @Query("""
            SELECT a FROM AuditLog a
            WHERE (:entityType IS NULL OR a.entityType = :entityType)
              AND (:actorId IS NULL OR a.actorEmployeeId = :actorId)
            ORDER BY a.eventAt DESC
            """)
    Page<AuditLog> search(@Param("entityType") String entityType,
                          @Param("actorId") Long actorId,
                          Pageable pageable);

    List<AuditLog> findTop10ByOrderByEventAtDesc();
}
