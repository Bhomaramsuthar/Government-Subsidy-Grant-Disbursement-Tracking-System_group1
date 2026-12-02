package com.sgdts.sgdts.disbursement;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
public interface PaymentJobRepository extends JpaRepository<PaymentJob, UUID> {
 List<PaymentJob> findByBatchIdOrderByCreatedAtAsc(UUID batchId);
 @org.springframework.data.jpa.repository.Query("select j.batchId from PaymentJob j where j.id=:id")
 java.util.Optional<UUID> batchIdForJob(UUID id);
 boolean existsByStageId(UUID stageId);
}
