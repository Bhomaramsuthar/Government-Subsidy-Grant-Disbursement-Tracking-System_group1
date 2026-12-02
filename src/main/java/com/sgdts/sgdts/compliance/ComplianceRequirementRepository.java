package com.sgdts.sgdts.compliance;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

@Repository
public interface ComplianceRequirementRepository extends JpaRepository<ComplianceRequirement, UUID> {

    Page<ComplianceRequirement> findAllByOrderByDueDateAsc(Pageable pageable);

    List<ComplianceRequirement> findByApplicationId(UUID applicationId);

    List<ComplianceRequirement> findByStageId(UUID stageId);

    List<ComplianceRequirement> findByStatus(ComplianceStatus status);


    List<ComplianceRequirement> findByDueDateLessThanAndStatusNotIn(LocalDate date, Collection<ComplianceStatus> statuses);

    List<ComplianceRequirement> findByDueDateAndStatusNotIn(LocalDate date, Collection<ComplianceStatus> statuses);
    boolean existsByApplicationIdAndTemplateId(UUID applicationId,UUID templateId);
    List<ComplianceRequirement> findByApplicationIdAndStageNameIgnoreCase(UUID applicationId,String stageName);
    List<ComplianceRequirement> findByStageIdAndMandatoryTrue(UUID stageId);
}
