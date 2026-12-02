package com.sgdts.sgdts.verification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
public interface VerificationAuditRepository extends JpaRepository<VerificationAuditEvent,UUID>{ List<VerificationAuditEvent> findByApplicationIdOrderByOccurredAtDesc(UUID applicationId); List<VerificationAuditEvent> findByTaskIdOrderByOccurredAtDesc(UUID taskId); }
