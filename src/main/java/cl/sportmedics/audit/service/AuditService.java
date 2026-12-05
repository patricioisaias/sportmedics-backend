package cl.sportmedics.audit.service;

import cl.sportmedics.audit.entity.AuditLog;
import cl.sportmedics.audit.repository.AuditLogRepository;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.user.entity.User;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(propagation = Propagation.REQUIRED)
    public void record(User actor, AuditAction action, String entityName, Long entityId, Map<String, Object> details) {
        AuditLog log = new AuditLog();
        log.setUser(actor);
        log.setAction(action);
        log.setEntityName(entityName);
        log.setEntityId(entityId);
        if (details != null && !details.isEmpty()) {
            log.setDetails(objectMapper.writeValueAsString(details));
        }
        auditLogRepository.save(log);
    }
}
