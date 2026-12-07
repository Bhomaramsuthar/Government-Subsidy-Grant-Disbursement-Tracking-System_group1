package com.sgdts.sgdts.verification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public interface VerificationTaskRepository extends JpaRepository<VerificationTask, UUID> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from VerificationTask t where t.id = :id")
    Optional<VerificationTask> lockById(UUID id);

    @org.springframework.data.jpa.repository.Query(value="""
        select t from VerificationTask t
        join GrantApplication a on a.id=t.applicationId
        join Beneficiary b on b.id=a.beneficiaryId
        join Scheme s on s.id=a.schemeId
        where ((:fieldCoordinator=false and lower(t.assignedOfficerId)=lower(:officerId))
             or (:fieldCoordinator=true and (
                 (t.stage=com.sgdts.sgdts.verification.VerificationStage.INITIAL_REVIEW and lower(t.assignedOfficerId)=lower(:officerId))
                 or (t.stage=com.sgdts.sgdts.verification.VerificationStage.FIELD_VERIFICATION and exists (
                     select previous.id from VerificationTask previous where previous.workflowId=t.workflowId
                       and previous.stage=com.sgdts.sgdts.verification.VerificationStage.INITIAL_REVIEW
                       and lower(previous.assignedOfficerId)=lower(:officerId)
                       and previous.status=com.sgdts.sgdts.verification.TaskStatus.COMPLETED
                       and previous.decision=com.sgdts.sgdts.verification.Decision.APPROVE)))))
          and (:activeOnly=false or t.status in (com.sgdts.sgdts.verification.TaskStatus.PENDING,com.sgdts.sgdts.verification.TaskStatus.ESCALATED))
          and (cast(:status as String) is null or t.status=:status)
          and (cast(:stage as String) is null or t.stage=:stage)
          and (t.stage <> com.sgdts.sgdts.verification.VerificationStage.FINANCE_REVIEW
               or exists (select so.id from SanctionOrder so where so.applicationId=t.applicationId))
          and (cast(:applicationRef as String) is null or (lower(cast(a.id as String)) = lower(cast(:applicationRef as String)) or lower(a.referenceNumber) like lower(concat('%',cast(:applicationRef as String),'%'))))
          and (cast(:beneficiaryName as String) is null or lower(b.fullName) like lower(concat('%',cast(:beneficiaryName as String),'%')))
          and (cast(:schemeName as String) is null or lower(s.name) like lower(concat('%',cast(:schemeName as String),'%')))
          and (cast(:location as String) is null or lower(b.district) like lower(concat('%',cast(:location as String),'%')) or lower(b.state) like lower(concat('%',cast(:location as String),'%')))
          and (cast(:fromDate as LocalDateTime) is null or a.submittedAt >= :fromDate)
          and (cast(:toDate as LocalDateTime) is null or a.submittedAt <= :toDate)
          and (cast(:dueBefore as LocalDateTime) is null or t.dueAt <= :dueBefore)
          and (cast(:priority as String) is null or (:priority='OVERDUE' and t.dueAt < :now and t.status in (com.sgdts.sgdts.verification.TaskStatus.PENDING,com.sgdts.sgdts.verification.TaskStatus.ESCALATED)) or (:priority='ESCALATED' and t.status=com.sgdts.sgdts.verification.TaskStatus.ESCALATED) or (:priority='NORMAL' and t.status=com.sgdts.sgdts.verification.TaskStatus.PENDING and t.dueAt >= :now))
        """, countQuery="""
        select count(t) from VerificationTask t
        join GrantApplication a on a.id=t.applicationId
        join Beneficiary b on b.id=a.beneficiaryId
        join Scheme s on s.id=a.schemeId
        where ((:fieldCoordinator=false and lower(t.assignedOfficerId)=lower(:officerId))
             or (:fieldCoordinator=true and (
                 (t.stage=com.sgdts.sgdts.verification.VerificationStage.INITIAL_REVIEW and lower(t.assignedOfficerId)=lower(:officerId))
                 or (t.stage=com.sgdts.sgdts.verification.VerificationStage.FIELD_VERIFICATION and exists (
                     select previous.id from VerificationTask previous where previous.workflowId=t.workflowId
                       and previous.stage=com.sgdts.sgdts.verification.VerificationStage.INITIAL_REVIEW
                       and lower(previous.assignedOfficerId)=lower(:officerId)
                       and previous.status=com.sgdts.sgdts.verification.TaskStatus.COMPLETED
                       and previous.decision=com.sgdts.sgdts.verification.Decision.APPROVE)))))
          and (:activeOnly=false or t.status in (com.sgdts.sgdts.verification.TaskStatus.PENDING,com.sgdts.sgdts.verification.TaskStatus.ESCALATED))
          and (cast(:status as String) is null or t.status=:status)
          and (cast(:stage as String) is null or t.stage=:stage)
          and (t.stage <> com.sgdts.sgdts.verification.VerificationStage.FINANCE_REVIEW
               or exists (select so.id from SanctionOrder so where so.applicationId=t.applicationId))
          and (cast(:applicationRef as String) is null or (lower(cast(a.id as String)) = lower(cast(:applicationRef as String)) or lower(a.referenceNumber) like lower(concat('%',cast(:applicationRef as String),'%'))))
          and (cast(:beneficiaryName as String) is null or lower(b.fullName) like lower(concat('%',cast(:beneficiaryName as String),'%')))
          and (cast(:schemeName as String) is null or lower(s.name) like lower(concat('%',cast(:schemeName as String),'%')))
          and (cast(:location as String) is null or lower(b.district) like lower(concat('%',cast(:location as String),'%')) or lower(b.state) like lower(concat('%',cast(:location as String),'%')))
          and (cast(:fromDate as LocalDateTime) is null or a.submittedAt >= :fromDate)
          and (cast(:toDate as LocalDateTime) is null or a.submittedAt <= :toDate)
          and (cast(:dueBefore as LocalDateTime) is null or t.dueAt <= :dueBefore)
          and (cast(:priority as String) is null or (:priority='OVERDUE' and t.dueAt < :now and t.status in (com.sgdts.sgdts.verification.TaskStatus.PENDING,com.sgdts.sgdts.verification.TaskStatus.ESCALATED)) or (:priority='ESCALATED' and t.status=com.sgdts.sgdts.verification.TaskStatus.ESCALATED) or (:priority='NORMAL' and t.status=com.sgdts.sgdts.verification.TaskStatus.PENDING and t.dueAt >= :now))
        """, nativeQuery=false)
    Page<VerificationTask> searchAssigned(@org.springframework.data.repository.query.Param("officerId") String officerId,
        @org.springframework.data.repository.query.Param("fieldCoordinator") boolean fieldCoordinator,
        @org.springframework.data.repository.query.Param("activeOnly") boolean activeOnly,
        @org.springframework.data.repository.query.Param("status") TaskStatus status,
        @org.springframework.data.repository.query.Param("stage") VerificationStage stage,
        @org.springframework.data.repository.query.Param("applicationRef") String applicationRef,
        @org.springframework.data.repository.query.Param("beneficiaryName") String beneficiaryName,
        @org.springframework.data.repository.query.Param("schemeName") String schemeName,
        @org.springframework.data.repository.query.Param("location") String location,
        @org.springframework.data.repository.query.Param("fromDate") LocalDateTime fromDate,
        @org.springframework.data.repository.query.Param("toDate") LocalDateTime toDate,
        @org.springframework.data.repository.query.Param("dueBefore") LocalDateTime dueBefore,
        @org.springframework.data.repository.query.Param("priority") String priority,
        @org.springframework.data.repository.query.Param("now") LocalDateTime now, Pageable pageable);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select t from VerificationTask t where t.id=:id")
    Optional<VerificationTask> lockForDecision(UUID id);
    boolean existsByApplicationIdAndHistoricalOrderReviewTrue(UUID applicationId);

    @org.springframework.data.jpa.repository.Query("""
        select t from VerificationTask t where lower(t.assignedOfficerId)=lower(:officerId) and t.stage=:stage
          and (:active=false or t.status in (com.sgdts.sgdts.verification.TaskStatus.PENDING, com.sgdts.sgdts.verification.TaskStatus.ESCALATED))
          and (t.stage<>com.sgdts.sgdts.verification.VerificationStage.FINANCE_REVIEW or exists
                (select o.id from SanctionOrder o where o.applicationId=t.applicationId))
        """)
    Page<VerificationTask> findFinancialWorkspaceTasks(String officerId, VerificationStage stage, boolean active, Pageable pageable);

    @org.springframework.data.jpa.repository.Query("""
        select distinct a.id from GrantApplication a, VerificationTask t, SanctionOrder o
        where a.id=t.applicationId and a.id=o.applicationId and lower(t.assignedOfficerId)=lower(:officerId)
          and t.stage=com.sgdts.sgdts.verification.VerificationStage.FINANCE_REVIEW
          and (:beneficiaryId is null or a.beneficiaryId=:beneficiaryId)
        """)
    List<UUID> financeApplicationIds(String officerId, UUID beneficiaryId);

    List<VerificationTask> findByWorkflowIdOrderByCreatedAtAsc(UUID workflowId);
    List<VerificationTask> findByApplicationId(UUID applicationId);

    Optional<VerificationTask> findByWorkflowIdAndStage(UUID workflowId, VerificationStage stage);

    /** Used by the escalation service to find overdue pending tasks. */
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<VerificationTask> findByStatusAndDueAtBefore(TaskStatus status, LocalDateTime cutoff);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<VerificationTask> findByStatusAndEscalationLevelInAndEscalatedAtBefore(
            TaskStatus status, List<EscalationLevel> levels, LocalDateTime cutoff);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    List<VerificationTask> findByStatusInAndDueAtBetween(List<TaskStatus> statuses,LocalDateTime from,LocalDateTime to);

    Page<VerificationTask> findByAssignedOfficerIdAndStatus(String officerId, TaskStatus status, Pageable pageable);

    Page<VerificationTask> findByAssignedOfficerIdAndStatusIn(String officerId, List<TaskStatus> statuses, Pageable pageable);

    Page<VerificationTask> findByAssignedOfficerIdOrderByCreatedAtDesc(String officerId, Pageable pageable);

    List<VerificationTask> findByAssignedOfficerIdIsNullAndStatusIn(List<TaskStatus> statuses);

    List<VerificationTask> findByWorkflowId(UUID workflowId);
    List<VerificationTask> findByAssignedOfficerIdIgnoreCaseOrderByCreatedAtDesc(String officerId);

    List<VerificationTask> findByWorkflowIdAndStageAndStatusIn(UUID workflowId, VerificationStage stage, List<TaskStatus> statuses);

    boolean existsByApplicationIdAndAssignedOfficerIdIgnoreCase(UUID applicationId, String assignedOfficerId);

    boolean existsByIdAndAssignedOfficerIdIgnoreCase(UUID id, String assignedOfficerId);

    @org.springframework.data.jpa.repository.Query("select case when count(currentTask)>0 then true else false end from VerificationTask currentTask, VerificationTask initialTask where currentTask.workflowId=initialTask.workflowId and currentTask.applicationId=:applicationId and currentTask.stage=com.sgdts.sgdts.verification.VerificationStage.FIELD_VERIFICATION and initialTask.stage=com.sgdts.sgdts.verification.VerificationStage.INITIAL_REVIEW and initialTask.status=com.sgdts.sgdts.verification.TaskStatus.COMPLETED and initialTask.decision=com.sgdts.sgdts.verification.Decision.APPROVE and lower(initialTask.assignedOfficerId)=lower(:officerId)")
    boolean existsCoordinatedFieldCase(@org.springframework.data.repository.query.Param("applicationId") UUID applicationId,
            @org.springframework.data.repository.query.Param("officerId") String officerId);

    @org.springframework.data.jpa.repository.Query("select distinct t.applicationId from VerificationTask t where lower(t.assignedOfficerId)=lower(:officerId)")
    List<UUID> findDistinctApplicationIdsByAssignedOfficerId(@org.springframework.data.repository.query.Param("officerId") String officerId);

    @org.springframework.data.jpa.repository.Query("select distinct currentTask.applicationId from VerificationTask currentTask, VerificationTask initialTask where currentTask.workflowId=initialTask.workflowId and currentTask.stage=com.sgdts.sgdts.verification.VerificationStage.FIELD_VERIFICATION and initialTask.stage=com.sgdts.sgdts.verification.VerificationStage.INITIAL_REVIEW and initialTask.status=com.sgdts.sgdts.verification.TaskStatus.COMPLETED and initialTask.decision=com.sgdts.sgdts.verification.Decision.APPROVE and lower(initialTask.assignedOfficerId)=lower(:officerId)")
    List<UUID> findDistinctCoordinatedApplicationIds(@org.springframework.data.repository.query.Param("officerId") String officerId);

    @org.springframework.data.jpa.repository.Query("select case when count(t)>0 then true else false end from VerificationTask t, GrantApplication a where a.id=t.applicationId and a.beneficiaryId=:beneficiaryId and lower(t.assignedOfficerId)=lower(:officerId)")
    boolean existsAssignedBeneficiary(@org.springframework.data.repository.query.Param("officerId") String officerId,
                                      @org.springframework.data.repository.query.Param("beneficiaryId") UUID beneficiaryId);

    @org.springframework.data.jpa.repository.Query("select case when count(currentTask)>0 then true else false end from VerificationTask currentTask, VerificationTask initialTask, GrantApplication app where currentTask.workflowId=initialTask.workflowId and app.id=currentTask.applicationId and app.beneficiaryId=:beneficiaryId and currentTask.stage=com.sgdts.sgdts.verification.VerificationStage.FIELD_VERIFICATION and initialTask.stage=com.sgdts.sgdts.verification.VerificationStage.INITIAL_REVIEW and initialTask.status=com.sgdts.sgdts.verification.TaskStatus.COMPLETED and initialTask.decision=com.sgdts.sgdts.verification.Decision.APPROVE and lower(initialTask.assignedOfficerId)=lower(:officerId)")
    boolean existsCoordinatedBeneficiary(@org.springframework.data.repository.query.Param("officerId") String officerId,
                                         @org.springframework.data.repository.query.Param("beneficiaryId") UUID beneficiaryId);
}
