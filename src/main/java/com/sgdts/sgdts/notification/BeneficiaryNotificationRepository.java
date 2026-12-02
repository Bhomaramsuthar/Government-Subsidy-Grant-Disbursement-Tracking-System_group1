package com.sgdts.sgdts.notification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;import java.util.UUID;
public interface BeneficiaryNotificationRepository extends JpaRepository<BeneficiaryNotification,UUID>{
 List<BeneficiaryNotification> findByApplicationIdOrderByCreatedAtDesc(UUID applicationId);
 List<BeneficiaryNotification> findAllByOrderByCreatedAtDesc();
 List<BeneficiaryNotification> findByBeneficiaryIdOrderByCreatedAtDesc(UUID beneficiaryId);
}
