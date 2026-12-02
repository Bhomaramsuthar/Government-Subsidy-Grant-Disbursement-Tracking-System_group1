package com.sgdts.sgdts.audit;
import org.springframework.data.domain.Page;import org.springframework.data.domain.Pageable;import org.springframework.data.jpa.repository.JpaRepository;import java.util.UUID;
public interface OperationalAuditRepository extends JpaRepository<OperationalAuditEvent,UUID>{Page<OperationalAuditEvent> findByResourceTypeAndResourceIdOrderByOccurredAtDesc(String resourceType,UUID resourceId,Pageable pageable);Page<OperationalAuditEvent> findAllByOrderByOccurredAtDesc(Pageable pageable);}
