package cl.duoc.sportmedics.audit.repository;

import cl.duoc.sportmedics.audit.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    Page<AuditLog> findByEntityNameAndEntityIdOrderByCreatedAtDesc(
            String entityName,
            Long entityId,
            Pageable pageable
    );
}
