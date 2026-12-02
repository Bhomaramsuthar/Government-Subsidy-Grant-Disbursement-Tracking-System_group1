package com.sgdts.sgdts.compliance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface ComplianceReminderLogRepository extends JpaRepository<ComplianceReminderLog, UUID> {

    Page<ComplianceReminderLog> findAllByOrderBySentAtDesc(Pageable pageable);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<ComplianceReminderLog> findTop100ByDeliveryStatusOrderByLastDeliveryAttemptAtAsc(String status);

    boolean existsByRequirementIdAndReminderType(UUID requirementId, String reminderType);
    boolean existsByRequirementIdAndReminderTypeAndScheduledDate(UUID requirementId,String reminderType,java.time.LocalDate scheduledDate);

    List<ComplianceReminderLog> findByRequirementId(UUID requirementId);
    long countByDeliveryStatus(String status);
}
