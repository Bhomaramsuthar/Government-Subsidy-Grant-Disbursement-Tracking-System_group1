package com.sgdts.sgdts.compliance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.UUID;

@Repository
public interface NonComplianceFlagRepository extends JpaRepository<NonComplianceFlag, UUID> {

    Page<NonComplianceFlag> findAllByOrderByCreatedAtDesc(Pageable pageable);

    List<NonComplianceFlag> findByApplicationId(UUID applicationId);

    List<NonComplianceFlag> findByRequirementId(UUID requirementId);

    boolean existsByRequirementIdAndStatus(UUID requirementId, NonComplianceFlagStatus status);
    java.util.Optional<NonComplianceFlag> findByRequirementIdAndStatus(UUID requirementId,NonComplianceFlagStatus status);

    @org.springframework.data.jpa.repository.Query("select f from NonComplianceFlag f where f.requirementId = :requirementId and f.status in :statuses order by f.createdAt desc")
    java.util.List<NonComplianceFlag> findActiveFlags(@org.springframework.data.repository.query.Param("requirementId") UUID requirementId,
            @org.springframework.data.repository.query.Param("statuses") java.util.Collection<NonComplianceFlagStatus> statuses);

    boolean existsByRequirementId(UUID requirementId);

    List<NonComplianceFlag> findByStatus(NonComplianceFlagStatus status);
    long countByStatusNotAndSeverity(NonComplianceFlagStatus status, NonComplianceSeverity severity);
}
