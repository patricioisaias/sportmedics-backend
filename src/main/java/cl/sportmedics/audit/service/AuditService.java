package cl.sportmedics.audit.service;

import cl.sportmedics.audit.dto.AuditLogResponse;
import cl.sportmedics.audit.entity.AuditLog;
import cl.sportmedics.audit.repository.AuditLogRepository;
import cl.sportmedics.audit.repository.AuditLogSpecifications;
import cl.sportmedics.common.enums.AuditAction;
import cl.sportmedics.common.exception.BusinessRuleException;
import cl.sportmedics.user.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.util.Map;

@Service
public class AuditService {

    private final AuditLogRepository auditLogRepository;
    private final ObjectMapper objectMapper;

    public AuditService(AuditLogRepository auditLogRepository, ObjectMapper objectMapper) {
        this.auditLogRepository = auditLogRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public Page<AuditLogResponse> findAll(
            AuditAction action,
            String entityName,
            Long userId,
            LocalDate fromDate,
            LocalDate toDate,
            Pageable pageable
    ) {
        if (fromDate != null && toDate != null && fromDate.isAfter(toDate)) {
            throw new BusinessRuleException("La fecha inicial no puede ser posterior a la fecha final");
        }
        return auditLogRepository.findAll(
                AuditLogSpecifications.withFilters(action, entityName, userId, fromDate, toDate),
                pageable
        ).map(AuditLogResponse::from);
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
