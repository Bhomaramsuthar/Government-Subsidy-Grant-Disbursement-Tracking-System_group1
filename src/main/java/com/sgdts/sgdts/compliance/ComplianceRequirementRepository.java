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

    @org.springframework.data.jpa.repository.Query("""
            select count(r) from ComplianceRequirement r, GrantApplication a
            where r.applicationId = a.id and a.beneficiaryId = :id and
            (r.status in (com.sgdts.sgdts.compliance.ComplianceStatus.PENDING,
                          com.sgdts.sgdts.compliance.ComplianceStatus.REJECTED)
              or (r.status = com.sgdts.sgdts.compliance.ComplianceStatus.OVERDUE and r.submittedAt is null))
            """)
    long pendingForBeneficiary(UUID id);

    List<ComplianceRequirement> findByApplicationId(UUID applicationId);
    @org.springframework.data.jpa.repository.Query("""
            select r from ComplianceRequirement r where r.applicationId in :applicationIds
            and (r.status in :reviewStatuses or (r.status = com.sgdts.sgdts.compliance.ComplianceStatus.OVERDUE
                and r.submittedAt is not null))
            """)
    Page<ComplianceRequirement> reviewQueue(Collection<UUID> applicationIds,
            Collection<ComplianceStatus> reviewStatuses, Pageable page);

    List<ComplianceRequirement> findByApplicationIdInAndDueDateLessThanAndStatusNotIn(
            Collection<UUID> applicationIds, LocalDate date, Collection<ComplianceStatus> statuses);
    long countByStatusNotIn(Collection<ComplianceStatus> statuses);
    long countByDueDateLessThanAndStatusNotIn(LocalDate date, Collection<ComplianceStatus> statuses);

    interface RegionalCompliance {
        String getRegion();
        long getOutstanding();
        long getOverdue();
    }

    @org.springframework.data.jpa.repository.Query("""
            select b.state as region, count(r) as outstanding,
                   sum(case when r.dueDate < :today then 1 else 0 end) as overdue
            from ComplianceRequirement r
            join GrantApplication a on a.id = r.applicationId
            join Beneficiary b on a.beneficiaryId = b.id
            where r.status not in :closed
            group by b.state
            order by b.state
            """)
    List<RegionalCompliance> regionalCompliance(LocalDate today, Collection<ComplianceStatus> closed);

    List<ComplianceRequirement> findByStageId(UUID stageId);

    List<ComplianceRequirement> findByStatus(ComplianceStatus status);


    List<ComplianceRequirement> findByDueDateLessThanAndStatusNotIn(LocalDate date, Collection<ComplianceStatus> statuses);

    List<ComplianceRequirement> findByDueDateAndStatusNotIn(LocalDate date, Collection<ComplianceStatus> statuses);
    boolean existsByApplicationIdAndTemplateId(UUID applicationId,UUID templateId);
    List<ComplianceRequirement> findByApplicationIdAndStageNameIgnoreCase(UUID applicationId,String stageName);
    List<ComplianceRequirement> findByStageIdAndMandatoryTrue(UUID stageId);
}
