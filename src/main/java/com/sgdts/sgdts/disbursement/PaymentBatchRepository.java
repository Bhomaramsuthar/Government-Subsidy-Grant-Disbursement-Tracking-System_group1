package com.sgdts.sgdts.disbursement;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;
public interface PaymentBatchRepository extends JpaRepository<PaymentBatch, UUID> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select row from PaymentBatch row where row.id=:id")
    java.util.Optional<PaymentBatch> lockById(UUID id);

    @org.springframework.data.jpa.repository.Query("""
        select b from PaymentBatch b where :allCases=true or
        (exists (select j.id from PaymentJob j where j.batchId=b.id) and
         not exists (select j.id from PaymentJob j where j.batchId=b.id and not exists
           (select t.id from VerificationTask t, SanctionOrder o where t.applicationId=j.applicationId
            and o.applicationId=t.applicationId and t.stage=com.sgdts.sgdts.verification.VerificationStage.FINANCE_REVIEW
            and lower(t.assignedOfficerId)=lower(:officer))))
        order by b.createdAt desc, b.id
        """)
    org.springframework.data.domain.Page<PaymentBatch> visible(boolean allCases, String officer, org.springframework.data.domain.Pageable page);

 }
