package com.sgdts.sgdts.utilization;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

@Repository
public interface FundUtilizationRepository extends JpaRepository<FundUtilization, UUID>, org.springframework.data.jpa.repository.JpaSpecificationExecutor<FundUtilization> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from FundUtilization u where u.disbursementStageId=:stage and u.category='STAGE_DISBURSEMENT'")
    java.util.Optional<FundUtilization> lockAllocation(UUID stage);

    @Query("select coalesce(sum(u.amountUtilized),0) from FundUtilization u where u.disbursementStageId=:stage and u.verificationStatus <> com.sgdts.sgdts.utilization.UtilizationVerificationStatus.REJECTED")
    BigDecimal utilizedByStage(UUID stage);

    interface StageTotals {
        UUID getStageId();
        BigDecimal getApproved();
    }

    @Query("""
            select u.disbursementStageId as stageId, sum(u.amountUtilized) as approved
            from FundUtilization u
            where u.disbursementStageId in :stageIds
                and u.verificationStatus = com.sgdts.sgdts.utilization.UtilizationVerificationStatus.VERIFIED
            group by u.disbursementStageId
            """)
    List<StageTotals> approvedByStages(java.util.Collection<UUID> stageIds);

    @Query("select sum(u.amountUtilized) from FundUtilization u, GrantApplication a where u.applicationId = a.id and a.beneficiaryId = :id and u.verificationStatus <> com.sgdts.sgdts.utilization.UtilizationVerificationStatus.REJECTED")
    BigDecimal reportedTotal(UUID id);

    List<FundUtilization> findByApplicationId(UUID applicationId);

    List<FundUtilization> findByDisbursementStageId(UUID stageId);

    @Query("SELECT COALESCE(SUM(case when u.disbursementStageId is null or u.category='STAGE_DISBURSEMENT' then u.amountDisbursed else 0 end), 0) FROM FundUtilization u WHERE u.applicationId = :applicationId")
    BigDecimal sumAmountDisbursedByApplicationId(@Param("applicationId") UUID applicationId);

    @Query("SELECT COALESCE(SUM(u.amountUtilized), 0) FROM FundUtilization u WHERE u.applicationId = :applicationId and u.verificationStatus <> com.sgdts.sgdts.utilization.UtilizationVerificationStatus.REJECTED")
    BigDecimal sumAmountUtilizedByApplicationId(@Param("applicationId") UUID applicationId);

    @Query("SELECT COALESCE(SUM(case when u.disbursementStageId is null or u.category='STAGE_DISBURSEMENT' then u.amountDisbursed else 0 end), 0) FROM FundUtilization u")
    BigDecimal sumTotalAmountDisbursed();

    @Query("SELECT COALESCE(SUM(u.amountUtilized), 0) FROM FundUtilization u WHERE u.verificationStatus <> com.sgdts.sgdts.utilization.UtilizationVerificationStatus.REJECTED")
    BigDecimal sumTotalAmountUtilized();

    long countByApplicationId(UUID applicationId);
}
