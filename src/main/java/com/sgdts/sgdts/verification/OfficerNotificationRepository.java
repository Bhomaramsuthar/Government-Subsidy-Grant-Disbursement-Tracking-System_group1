package com.sgdts.sgdts.verification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface OfficerNotificationRepository extends JpaRepository<OfficerNotification, UUID> {
    Page<OfficerNotification> findByOfficerIdOrderByCreatedAtDesc(String officerId, Pageable pageable);
    long countByOfficerIdAndReadFalse(String officerId);
    boolean existsByTaskIdAndEventTypeAndOfficerIdIgnoreCase(UUID taskId, String eventType, String officerId);
}
