package com.sgdts.sgdts.audit;
import org.springframework.data.domain.Page;import org.springframework.data.domain.Pageable;import org.springframework.data.jpa.repository.JpaRepository;import java.util.UUID;
public interface OperationalAuditRepository extends JpaRepository<OperationalAuditEvent,UUID>,
        org.springframework.data.jpa.repository.JpaSpecificationExecutor<OperationalAuditEvent> {
    Page<OperationalAuditEvent> findByResourceTypeAndResourceIdOrderByOccurredAtDesc(String resourceType, UUID resourceId, Pageable pageable);
    java.util.List<OperationalAuditEvent> findByApplicationIdAndActionInOrderByOccurredAtAsc(UUID applicationId, java.util.Collection<String> actions);
}
