package com.sgdts.sgdts.disbursement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DisbursementPlanRepository extends JpaRepository<DisbursementPlan, UUID> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select row from DisbursementPlan row where row.id=:id")
    java.util.Optional<DisbursementPlan> lockById(UUID id);


    interface EligibleApplication {
        UUID getId();
        String getReferenceNumber();
        String getBeneficiaryName();
        java.math.BigDecimal getSanctionedAmount();
    }

    @org.springframework.data.jpa.repository.Query("""
        select a.id as id, a.referenceNumber as referenceNumber, o.beneficiaryName as beneficiaryName,
               o.sanctionedAmount as sanctionedAmount
        from GrantApplication a, SanctionOrder o where a.id=o.applicationId and o.validatedAt is not null
        and a.status=com.sgdts.sgdts.application.ApplicationStatus.APPROVED
        and (:allCases=true or exists (select t.id from VerificationTask t where t.applicationId=a.id
            and t.stage=com.sgdts.sgdts.verification.VerificationStage.FINANCE_REVIEW and lower(t.assignedOfficerId)=lower(:officer)))
        order by o.validatedAt desc, a.id
        """)
    org.springframework.data.domain.Page<EligibleApplication> eligible(boolean allCases, String officer, org.springframework.data.domain.Pageable page);

    boolean existsByApplicationId(UUID applicationId);

    Optional<DisbursementPlan> findByApplicationId(UUID applicationId);

    boolean existsByApplicationIdAndPlanStatusIn(UUID applicationId, Collection<DisbursementStatus> statuses);

    List<DisbursementPlan> findByPlanStatus(DisbursementStatus status);
}
