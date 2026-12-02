package com.sgdts.sgdts.notification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import java.util.List;import java.util.UUID;
public interface BeneficiaryNotificationRepository extends JpaRepository<BeneficiaryNotification,UUID>{
 boolean existsByEventKey(String eventKey);
 List<BeneficiaryNotification> findByBeneficiaryIdOrderByCreatedAtDescIdDesc(UUID beneficiaryId, Pageable page);
 List<BeneficiaryNotification> findByBeneficiaryIdAndApplicationIdOrderByCreatedAtDescIdDesc(
         UUID beneficiaryId, UUID applicationId, Pageable page);
}
