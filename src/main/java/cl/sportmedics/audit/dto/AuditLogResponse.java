package cl.sportmedics.audit.dto;

import cl.sportmedics.audit.entity.AuditLog;
import cl.sportmedics.common.enums.AuditAction;

import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        AuditAction action,
        String entityName,
        Long entityId,
        String details,
        Long userId,
        String username,
        String userFullName,
        LocalDateTime createdAt
) {
    public static AuditLogResponse from(AuditLog log) {
        return new AuditLogResponse(
                log.getId(),
                log.getAction(),
                log.getEntityName(),
                log.getEntityId(),
                log.getDetails(),
                log.getUser() != null ? log.getUser().getId() : null,
                log.getUser() != null ? log.getUser().getUsername() : null,
                log.getUser() != null ? log.getUser().getFullName() : "Sistema",
                log.getCreatedAt()
        );
    }
}
