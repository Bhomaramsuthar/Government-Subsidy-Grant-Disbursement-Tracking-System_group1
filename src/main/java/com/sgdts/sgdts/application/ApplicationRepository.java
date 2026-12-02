package com.sgdts.sgdts.application;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Repository
public interface ApplicationRepository extends JpaRepository<GrantApplication, UUID> {

    @Query("""
        select a from GrantApplication a where a.status=com.sgdts.sgdts.application.ApplicationStatus.APPROVED
        and exists(select w.id from VerificationWorkflow w where w.applicationId=a.id and w.status=com.sgdts.sgdts.verification.TaskStatus.COMPLETED
          and w.finalDecision=com.sgdts.sgdts.verification.Decision.APPROVE)
        and not exists(select o.id from SanctionOrder o where o.applicationId=a.id and (o.recordedAt is null or o.validatedAt is not null))
        """)
    Page<GrantApplication> historicalSanctionCases(Pageable pageable);
    @Query("select a.beneficiaryId from GrantApplication a where a.id = :id")
    Optional<UUID> beneficiaryIdForApplication(UUID id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from GrantApplication a where a.id = :id")
    Optional<GrantApplication> findForUpdate(UUID id);

    Optional<GrantApplication> findByReferenceNumber(String referenceNumber);

    Page<GrantApplication> findByBeneficiaryId(UUID beneficiaryId, Pageable pageable);

    Page<GrantApplication> findBySchemeId(UUID schemeId, Pageable pageable);

    Page<GrantApplication> findByStatus(ApplicationStatus status, Pageable pageable);

    @Query("select a from GrantApplication a where a.id in :ids and (:schemeId is null or a.schemeId=:schemeId) and (:status is null or a.status=:status)")
    Page<GrantApplication> findScoped(@Param("ids") List<UUID> ids, @Param("schemeId") UUID schemeId,
                                      @Param("status") ApplicationStatus status, Pageable pageable);

    boolean existsByBeneficiaryIdAndSchemeId(UUID beneficiaryId, UUID schemeId);

    long countByBeneficiaryIdAndSubmittedAtIsNotNull(UUID beneficiaryId);
    long countByBeneficiaryIdAndStatusIn(UUID beneficiaryId, List<ApplicationStatus> statuses);

    @Query("select a from GrantApplication a where a.beneficiaryId=:beneficiaryId and (:schemeId is null or a.schemeId=:schemeId) and (:status is null or a.status=:status)")
    Page<GrantApplication> findForBeneficiary(UUID beneficiaryId, UUID schemeId, ApplicationStatus status, Pageable pageable);

    boolean existsByBeneficiaryIdAndSchemeIdAndStatusIn(
            UUID beneficiaryId, UUID schemeId, List<ApplicationStatus> statuses);
}
