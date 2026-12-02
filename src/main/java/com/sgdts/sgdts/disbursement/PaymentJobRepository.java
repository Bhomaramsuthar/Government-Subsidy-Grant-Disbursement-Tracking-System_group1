package com.sgdts.sgdts.disbursement;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
public interface PaymentJobRepository extends JpaRepository<PaymentJob, UUID> {
 @org.springframework.data.jpa.repository.Query("select sum(j.amount) from PaymentJob j where j.beneficiaryId = :id and j.status = com.sgdts.sgdts.disbursement.PaymentJobStatus.SUCCESS")
 java.math.BigDecimal successfulTotal(UUID id);
 List<PaymentJob> findByApplicationId(UUID applicationId);
 List<PaymentJob> findByBatchIdOrderByCreatedAtAsc(UUID batchId);
 @org.springframework.data.jpa.repository.Query("select j.batchId from PaymentJob j where j.id=:id")
 java.util.Optional<UUID> batchIdForJob(UUID id);
 boolean existsByStageId(UUID stageId);
}
