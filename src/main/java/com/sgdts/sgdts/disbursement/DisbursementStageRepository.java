package com.sgdts.sgdts.disbursement;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.Collection;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface DisbursementStageRepository extends JpaRepository<DisbursementStage, UUID> {

    List<DisbursementStage> findByPlanIdOrderByStageNumberAsc(UUID planId);

    Optional<DisbursementStage> findByPlanIdAndStageNumber(UUID planId, int stageNumber);

    boolean existsByPlanIdAndStageNumber(UUID planId, int stageNumber);

    List<DisbursementStage> findByStatus(DisbursementStageStatus status);

    @Query("select distinct s.planId from DisbursementStage s where s.id in :ids order by s.planId")
    List<UUID> planIdsForStages(Collection<UUID> ids);

    @Query("""
        select s from DisbursementStage s, DisbursementPlan p, SanctionOrder o
        where s.planId=p.id and s.status=com.sgdts.sgdts.disbursement.DisbursementStageStatus.READY
        and p.planStatus=com.sgdts.sgdts.disbursement.DisbursementStatus.ACTIVE and o.applicationId=p.applicationId and o.validatedAt is not null
        and not exists (select j.id from PaymentJob j where j.stageId=s.id)
        and (:allCases=true or exists (select t.id from VerificationTask t where t.applicationId=p.applicationId
            and t.stage=com.sgdts.sgdts.verification.VerificationStage.FINANCE_REVIEW and lower(t.assignedOfficerId)=lower(:officer)))
        order by s.scheduledDate, s.id
        """)
    org.springframework.data.domain.Page<DisbursementStage> ready(boolean allCases, String officer, org.springframework.data.domain.Pageable page);

    long countByPlanId(UUID planId);

    long countByPlanIdAndStatus(UUID planId, DisbursementStageStatus status);

    @Query("SELECT COALESCE(SUM(s.amount), 0) FROM DisbursementStage s WHERE s.planId = :planId AND s.status != :excludeStatus")
    BigDecimal sumAmountByPlanIdAndStatusNot(@Param("planId") UUID planId, @Param("excludeStatus") DisbursementStageStatus excludeStatus);

    @Query("SELECT COALESCE(SUM(s.amount), 0) FROM DisbursementStage s WHERE s.planId = :planId")
    BigDecimal sumAmountByPlanId(@Param("planId") UUID planId);
}
