package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.application.ApplicationService;
import com.sgdts.sgdts.application.ApplicationStatus;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.ConflictException;
import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.notification.BeneficiaryNotificationService;
import com.sgdts.sgdts.eligibility.EligibilityAssessment;
import com.sgdts.sgdts.eligibility.EligibilityAssessmentRepository;
import com.sgdts.sgdts.scheme.Scheme;
import com.sgdts.sgdts.scheme.SchemeService;
import com.sgdts.sgdts.verification.dto.RecordDecisionRequest;
import com.sgdts.sgdts.verification.dto.TaskResponse;
import com.sgdts.sgdts.verification.dto.WorkflowResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class VerificationService {

    /** Default task SLA: 3 working days (72 hours). */
    private static final long TASK_DUE_HOURS = 72L;

    private final VerificationWorkflowRepository workflowRepository;
    private final VerificationTaskRepository taskRepository;
    private final ApplicationService applicationService;
    private final SchemeService schemeService;
    private final EligibilityAssessmentRepository assessmentRepository;
    private final RoutingService routingService;
    @Autowired(required = false)
    private BeneficiaryNotificationService beneficiaryNotificationService;
    @Autowired(required = false) private OfficerProfileRepository officerProfiles;
    @Autowired private com.sgdts.sgdts.audit.OperationalAuditService operationalAudit;
    @Autowired private org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired(required = false) private VerificationAuditRepository verificationAudits;
    @Autowired(required = false) private OfficerNotificationRepository officerNotifications;
    @Autowired(required = false) private SchemeVerificationRequirementRepository schemeRequirements;
    @Autowired(required = false) private VerificationChecklistRepository verificationChecklists;
    @Autowired(required = false) private VerificationReportRepository verificationReports;
    @Autowired(required = false) private com.sgdts.sgdts.security.UserAccountRepository userAccounts;

    /**
     * Creates a verification workflow for an application that has passed
     * eligibility review. Idempotent: if a workflow already exists for the
     * application, the existing one is returned.
     */
    public WorkflowResponse createWorkflow(UUID applicationId) {
        return workflowRepository.findByApplicationId(applicationId)
                .map(this::buildResponse)
                .orElseGet(() -> doCreateWorkflow(applicationId));
    }

    private WorkflowResponse doCreateWorkflow(UUID applicationId) {
        GrantApplication app = applicationService.findApplication(applicationId);

        if (app.getStatus() != ApplicationStatus.ELIGIBILITY_REVIEW) {
            throw new BusinessException(
                    "Workflow can only be created for applications in ELIGIBILITY_REVIEW status. Current: "
                    + app.getStatus());
        }

        EligibilityAssessment assessment = assessmentRepository.findByApplicationId(applicationId)
                .orElseThrow(() -> new BusinessException(
                        "No eligibility assessment found for application: " + applicationId));

        Scheme scheme = schemeService.findScheme(app.getSchemeId());

        List<String> stages = routingService.determineStages(
                scheme.getRoutingRules(),
                assessment.getNormalizedScore(),
                app.getRequestedAmount());

        stages = sanctionRoute(stages);
        orderUpcomingReviews(stages, -1);

        VerificationWorkflow workflow = VerificationWorkflow.builder()
                .applicationId(applicationId)
                .schemeId(app.getSchemeId())
                .stages(stages)
                .currentStageIndex(0)
                .status(TaskStatus.PENDING)
                .build();
        VerificationWorkflow savedWf = workflowRepository.save(workflow);

        // Create first task
        VerificationTask firstTask = createTask(savedWf, stages.get(0));

        // Update application status
        applicationService.updateVerificationState(applicationId, stages.get(0),
                ApplicationStatus.UNDER_VERIFICATION);

        log.info("Created verification workflow id={} for appId={} stages={}",
                savedWf.getId(), applicationId, stages);
        return WorkflowResponse.from(savedWf, List.of(firstTask));
    }

    static List<String> sanctionRoute(List<String> configured) {
        var route = new java.util.ArrayList<>(configured);
        route.removeIf(stage -> stage.equals("SENIOR_APPROVAL") || stage.equals("FINANCE_REVIEW"));
        if (route.isEmpty()) route.add("INITIAL_REVIEW");
        route.add("SENIOR_APPROVAL");
        route.add("FINANCE_REVIEW");
        return route;
    }

    @Transactional(readOnly = true)
    public WorkflowResponse getWorkflow(UUID applicationId) {
        VerificationWorkflow wf = workflowRepository.findByApplicationId(applicationId)
                .orElseThrow(() -> new NotFoundException(
                        "No verification workflow found for application: " + applicationId));
        return buildResponse(wf);
    }

    public Page<TaskResponse> officerTasks(String officerId, com.sgdts.sgdts.security.SgdtsRole role, boolean active, Pageable pageable) {
        VerificationStage roleStage=switch(role) {
            case FIELD_VERIFICATION_OFFICER -> VerificationStage.FIELD_VERIFICATION;
            case DISTRICT_OFFICER -> VerificationStage.DISTRICT_REVIEW;
            case SANCTIONING_OFFICER -> VerificationStage.SENIOR_APPROVAL;
            case FINANCE_OFFICER -> VerificationStage.FINANCE_REVIEW;
            default -> null;
        };
        return taskRepository.searchAssigned(officerId, role==com.sgdts.sgdts.security.SgdtsRole.FIELD_OFFICER,
                active, null, roleStage, null, null, null, null, null, null, null, null,
                LocalDateTime.now(), pageable).map(TaskResponse::from);
    }

    public Page<TaskResponse> getPendingTasks(String officerId, Pageable pageable) {
        List<TaskStatus> queueStatuses = List.of(TaskStatus.PENDING, TaskStatus.ESCALATED);
        return taskRepository.findByAssignedOfficerIdAndStatusIn(officerId, queueStatuses, pageable).map(TaskResponse::from);
    }

    @Transactional(readOnly = true)
    public Page<TaskResponse> getTaskHistory(String officerId, Pageable pageable) {
        return taskRepository.findByAssignedOfficerIdOrderByCreatedAtDesc(officerId, pageable).map(TaskResponse::from);
    }

    /**
     * Records a verification decision on a task.
     * Enforces valid task transitions, authorized officer checks, and separation-of-duties policy.
     */
    public TaskResponse recordDecision(UUID taskId, RecordDecisionRequest request) {
        VerificationTask task = findTask(taskId);

        if (task.getStage() == VerificationStage.SENIOR_APPROVAL || task.getStage() == VerificationStage.FINANCE_REVIEW) {
            throw new AccessDeniedException("Use the assigned sanction or financial validation action for this stage");
        }
        return applyDecision(task, request);
    }

    TaskResponse applyDecision(VerificationTask task, RecordDecisionRequest request) {
        UUID taskId = task.getId();
        if (task.isTerminal()) {
            throw new ConflictException("Task is already in a terminal state: " + task.getStatus());
        }

        if (task.getStatus() == TaskStatus.ESCALATED && request.getDecision() != Decision.APPROVE
                && request.getDecision() != Decision.REJECT) {
            throw new BusinessException("Escalated tasks can only be APPROVED or REJECTED");
        }

        VerificationWorkflow workflow = workflowRepository.findById(task.getWorkflowId())
                .orElseThrow(() -> new NotFoundException("Workflow", task.getWorkflowId()));

        String actor = request.getActorId() != null ? request.getActorId().trim() : null;

        // The controller supplies actor from the validated session principal.
        // Never allow an unassigned or differently assigned task to be claimed
        // by sending an officer ID in the decision body.
        if (actor == null || actor.isBlank()) {
            throw new AccessDeniedException("An authenticated officer identity is required");
        }
        if (task.getAssignedOfficerId() == null || !task.getAssignedOfficerId().equalsIgnoreCase(actor)) {
            throw new AccessDeniedException("This verification task is not assigned to the authenticated officer");
        }

        {

            // Enforce separation of duties: cannot approve a subsequent stage if actor already approved an earlier stage
            if (request.getDecision() == Decision.APPROVE) {
                List<VerificationTask> allTasks = taskRepository.findByWorkflowIdOrderByCreatedAtAsc(workflow.getId());
                boolean alreadyApprovedEarlier = allTasks.stream()
                        .filter(t -> t.getStage() != task.getStage() && !t.getId().equals(taskId))
                        .filter(t -> t.getDecision() == Decision.APPROVE)
                        .anyMatch(t -> actor.equalsIgnoreCase(t.getAssignedOfficerId()));

                if (alreadyApprovedEarlier) {
                    throw new AccessDeniedException("Separation of duties violation: officer " + actor
                            + " already approved an earlier stage for this application");
                }
            }

        }

        task.setDecision(request.getDecision());
        task.setComments(request.getComments());

        if (request.getDecision() == Decision.FLAG_FOR_REVIEW) {
            task.setStatus(TaskStatus.ESCALATED);
            if (task.getEscalationLevel() == EscalationLevel.NONE) {
                task.setEscalationLevel(EscalationLevel.LEVEL_1);
            }
            task.getEscalationHistory().add("FLAG_FOR_REVIEW:" + LocalDateTime.now() + ":Flagged for review by " + actor);
            taskRepository.save(task);
            return TaskResponse.from(task);
        }

        task.setCompletedAt(LocalDateTime.now());
        task.setStatus(TaskStatus.COMPLETED);
        taskRepository.save(task);

        switch (request.getDecision()) {
            case APPROVE -> handleApprove(workflow, task);
            case REJECT -> handleReject(workflow);
            case RETURN_FOR_CORRECTION -> handleReturn(workflow);
            default -> {}
        }

        if (beneficiaryNotificationService != null) {
            ApplicationStatus status = applicationService.findApplication(workflow.getApplicationId()).getStatus();
            beneficiaryNotificationService.queueDecisionNotice(workflow.getApplicationId(), status);
        }

        return TaskResponse.from(task);
    }

    public TaskResponse recordDecision(UUID taskId,RecordDecisionRequest request,com.sgdts.sgdts.security.AccountPrincipal principal) {
        VerificationTask task=findTask(taskId);
        com.sgdts.sgdts.security.SgdtsRole required=switch(task.getStage()) {
            case INITIAL_REVIEW->com.sgdts.sgdts.security.SgdtsRole.FIELD_OFFICER;
            case FIELD_VERIFICATION->com.sgdts.sgdts.security.SgdtsRole.FIELD_VERIFICATION_OFFICER;
            case DISTRICT_REVIEW->com.sgdts.sgdts.security.SgdtsRole.DISTRICT_OFFICER;
            case SENIOR_APPROVAL->com.sgdts.sgdts.security.SgdtsRole.SANCTIONING_OFFICER;
            case FINANCE_REVIEW->com.sgdts.sgdts.security.SgdtsRole.FINANCE_OFFICER;
        };
        if(principal==null||principal.role()!=required) throw new AccessDeniedException("This role cannot decide the current verification stage");
        if(principal.officerId()==null||!principal.officerId().equalsIgnoreCase(request.getActorId())) throw new AccessDeniedException("Decision actor must be the authenticated officer");
        TaskResponse response=recordDecision(taskId,request);
        if(verificationAudits!=null) verificationAudits.save(VerificationAuditEvent.builder().taskId(taskId).applicationId(task.getApplicationId()).actorId(principal.officerId()).actorRole(principal.role().name()).action("DECISION_RECORDED").resourceType("VERIFICATION_TASK").resourceId(taskId).reason(request.getComments()).outcome(request.getDecision().name()).build());
        if (operationalAudit != null) operationalAudit.record(principal, "VERIFICATION_DECISION", "VERIFICATION_TASK",
                taskId, task.getApplicationId(), null, "SUCCESS", "decision=" + request.getDecision());
        return response;
    }

    public TaskResponse reassignTask(UUID taskId, String newOfficerId) {
        VerificationTask task = findTask(taskId);
        if (task.isTerminal()) {
            throw new BusinessException("Cannot reassign a task in terminal state: " + task.getStatus());
        }
        task.setAssignedOfficerId(newOfficerId != null ? newOfficerId.trim() : null);
        task.setAssignedOfficerType(OfficerType.fromOfficerId(task.getAssignedOfficerId()));
        task.setAssignedAt(LocalDateTime.now());
        return TaskResponse.from(taskRepository.save(task));
    }

    public TaskResponse reassignTask(UUID taskId, String newOfficerId, String reason, com.sgdts.sgdts.security.AccountPrincipal actor) {
        if(actor==null || (actor.role()!=com.sgdts.sgdts.security.SgdtsRole.FIELD_OFFICER && actor.role()!=com.sgdts.sgdts.security.SgdtsRole.ADMINISTRATOR))
            throw new AccessDeniedException("Only field coordination staff or administrators may assign verification work");
        if(reason==null || reason.trim().length()<8) throw new BusinessException("Assignment or reassignment reason must contain at least 8 characters");
        VerificationTask task=taskRepository.lockById(taskId).orElseThrow(()->new NotFoundException("Verification task",taskId));
        if(task.isTerminal()) throw new ConflictException("Cannot reassign a completed or cancelled task");
        boolean coordinatorOwnsThisStage=task.getStage()==VerificationStage.INITIAL_REVIEW && task.getAssignedOfficerId()!=null && task.getAssignedOfficerId().equalsIgnoreCase(actor.officerId());
        boolean coordinatorOwnsThisCase=actor.role()==com.sgdts.sgdts.security.SgdtsRole.FIELD_OFFICER && actor.officerId()!=null && task.getStage()==VerificationStage.FIELD_VERIFICATION && taskRepository.findByWorkflowIdOrderByCreatedAtAsc(task.getWorkflowId()).stream().anyMatch(previous->previous.getStage()==VerificationStage.INITIAL_REVIEW && previous.getStatus()==TaskStatus.COMPLETED && previous.getDecision()==Decision.APPROVE && actor.officerId().equalsIgnoreCase(previous.getAssignedOfficerId()));
        if(actor.role()==com.sgdts.sgdts.security.SgdtsRole.FIELD_OFFICER && !coordinatorOwnsThisStage && !coordinatorOwnsThisCase)
            throw new AccessDeniedException("A field coordinator may route only work from their assigned district case");
        if(officerProfiles==null) throw new BusinessException("Officer profile and jurisdiction registry is unavailable");
        String staffId = newOfficerId == null ? "" : newOfficerId.trim();
        var account = userAccounts == null ? java.util.Optional.<com.sgdts.sgdts.security.UserAccount>empty()
                : userAccounts.lockByOfficerId(staffId).filter(com.sgdts.sgdts.security.UserAccount::isActive);
        OfficerProfile target=officerProfiles.findByOfficerIdIgnoreCase(staffId)
                .filter(profile -> profile.isActive() && profile.getAvailability()==OfficerAvailability.AVAILABLE)
                .orElseThrow(()->new BusinessException("Target officer must be available with an effective jurisdiction"));
        if(account.filter(a->roleFor(target.getOfficerType())==a.getRole()).isEmpty())
            throw new BusinessException("Target officer account must be active and match the registered profile role");
        OfficerType requiredType=switch(task.getStage()) {case INITIAL_REVIEW->OfficerType.FIELD_COORDINATOR;case FIELD_VERIFICATION->OfficerType.FIELD_VERIFICATION;case DISTRICT_REVIEW->OfficerType.DISTRICT_NODAL;case SENIOR_APPROVAL->OfficerType.STATE_REVIEW;case FINANCE_REVIEW->OfficerType.FINANCE_SANCTION;};
        if(target.getOfficerType()!=requiredType) throw new BusinessException("Target officer is not qualified for the task's workflow stage");
        // Profiles provisioned through administration have a validated, effective jurisdiction.
        if (!matchesCaseJurisdiction(task, target, account.orElseThrow()))
            throw new BusinessException("Target officer is outside the application's jurisdiction");
        if(actor.role()==com.sgdts.sgdts.security.SgdtsRole.FIELD_OFFICER) {
            OfficerProfile coordinator=officerProfiles.findByOfficerIdIgnoreCase(actor.officerId()).filter(OfficerProfile::isActive)
                    .orElseThrow(()->new AccessDeniedException("Field coordinator has no active jurisdiction profile"));
            if(!coordinator.getStateCode().equalsIgnoreCase(target.getStateCode()) || !coordinator.getDistrictCode().equalsIgnoreCase(target.getDistrictCode()))
                throw new AccessDeniedException("Target officer is outside the coordinator's authorized district");
            if(task.getStage()!=VerificationStage.FIELD_VERIFICATION) throw new AccessDeniedException("Field coordinators may assign field verification work only");
        }
        String previous=task.getAssignedOfficerId();
        if (target.getOfficerId().equalsIgnoreCase(previous)) return TaskResponse.from(task);
        task.setAssignedOfficerId(target.getOfficerId());task.setAssignedOfficerType(target.getOfficerType());task.setAssignedAt(LocalDateTime.now());
        VerificationTask saved=taskRepository.save(task);
        if (operationalAudit != null)
            operationalAudit.record(actor, previous==null?"TASK_ASSIGNED":"TASK_REASSIGNED", "VERIFICATION_TASK",
                    taskId, task.getApplicationId(), reason, "SUCCESS", previous+" -> "+target.getOfficerId());
        if(verificationAudits!=null) verificationAudits.save(VerificationAuditEvent.builder().taskId(taskId).applicationId(task.getApplicationId()).actorId(actor.officerId()==null?actor.email():actor.officerId()).actorRole(actor.role().name()).action(previous==null?"TASK_ASSIGNED":"TASK_REASSIGNED").resourceType("VERIFICATION_TASK").resourceId(taskId).reason(reason.trim()).outcome("Assigned to "+target.getOfficerId()+(previous==null?"":" from "+previous)).build());
        if(officerNotifications!=null) officerNotifications.save(OfficerNotification.builder().officerId(target.getOfficerId()).eventType(previous==null?"TASK_ASSIGNED":"TASK_REASSIGNED").message("A verification task has been assigned to your officer account").applicationId(task.getApplicationId()).taskId(taskId).build());
        if(officerNotifications!=null&&task.getStage()==VerificationStage.DISTRICT_REVIEW&&verificationReports!=null&&verificationReports.findFirstByApplicationIdOrderBySubmittedAtDesc(task.getApplicationId()).isPresent()) officerNotifications.save(OfficerNotification.builder().officerId(target.getOfficerId()).eventType("REPORT_SUBMITTED").message("A submitted field verification report is awaiting your district review").applicationId(task.getApplicationId()).taskId(taskId).build());
        return TaskResponse.from(saved);
    }

    private boolean matchesCaseJurisdiction(VerificationTask task, OfficerProfile target,
            com.sgdts.sgdts.security.UserAccount account) {
        var today = com.sgdts.sgdts.security.JurisdictionAssignmentsController.today();
        var locality = jdbc.query("select jurisdiction_locality_id from grant_application where id=? for update",
                (r,n)->java.util.Optional.ofNullable(r.getObject(1,UUID.class)),task.getApplicationId());
        if (target.getEffectiveFrom()==null && target.getEffectiveUntil()==null
                && (locality.isEmpty() || locality.getFirst().isEmpty())) return true;
        boolean stateLevel = target.getOfficerType() == OfficerType.STATE_REVIEW
                || target.getOfficerType() == OfficerType.FINANCE_SANCTION;
        return jdbc.queryForObject("""
                with recursive case_localities(id,parent_id) as (
                    select n.id,n.parent_id from jurisdiction_nodes n
                    join grant_application g on g.jurisdiction_locality_id=n.id where g.id=? and n.active=true
                    union all
                    select p.id,p.parent_id from jurisdiction_nodes p join case_localities child on child.parent_id=p.id
                    where p.active=true
                )
                select count(*) from grant_application a join beneficiaries b on b.id=a.beneficiary_id
                join analytics_jurisdictions j
                    on lower(trim(b.state)) in (lower(trim(j.state_name)),lower(trim(j.state_code)))
                    and lower(trim(b.district)) in (lower(trim(j.district_name)),lower(trim(j.district_code)))
                where a.id=? and j.active=true and (
                    (?=true and upper(trim(j.state_code))=? and (?=true or upper(trim(j.district_code))=?))
                    or exists (select 1 from officer_jurisdictions x where x.account_id=? and x.district_id=j.id
                         and x.primary_assignment=false and x.role=?
                         and (x.locality_id is null or x.locality_id in (select id from case_localities))
                         and x.effective_from<=?
                         and (x.effective_until is null or x.effective_until>=?)))
                """, Long.class, task.getApplicationId(), task.getApplicationId(), target.acceptsAssignments(today), target.getStateCode(),
                stateLevel, target.getDistrictCode(),account.getId(),account.getRole().name(),today,today) == 1;
    }

    private com.sgdts.sgdts.security.SgdtsRole roleFor(OfficerType type){return switch(type){case FIELD_COORDINATOR,BLOCK_PROGRAMME->com.sgdts.sgdts.security.SgdtsRole.FIELD_OFFICER;case FIELD_VERIFICATION->com.sgdts.sgdts.security.SgdtsRole.FIELD_VERIFICATION_OFFICER;case DISTRICT_NODAL->com.sgdts.sgdts.security.SgdtsRole.DISTRICT_OFFICER;case STATE_REVIEW->com.sgdts.sgdts.security.SgdtsRole.SANCTIONING_OFFICER;case FINANCE_SANCTION->com.sgdts.sgdts.security.SgdtsRole.FINANCE_OFFICER;case GENERAL_VERIFICATION->throw new BusinessException("General verification profiles cannot receive operational tasks");};}

    /** Completes field verification as a stage transition only after a report has been durably saved. */
    public TaskResponse completeFieldReport(UUID taskId, String officerId, String reportOutcome) {
        VerificationTask task=findTask(taskId);
        VerificationWorkflow workflow=workflowRepository.findById(task.getWorkflowId()).orElseThrow(()->new NotFoundException("Workflow",task.getWorkflowId()));
        if(task.getStage()!=VerificationStage.FIELD_VERIFICATION || !workflow.hasNextStage()
                || !VerificationStage.DISTRICT_REVIEW.name().equals(workflow.getStages().get(workflow.getCurrentStageIndex()+1)))
            throw new BusinessException("Submitted field reports must advance to the configured district review stage");
        RecordDecisionRequest transition=new RecordDecisionRequest();transition.setActorId(officerId);transition.setDecision(Decision.APPROVE);
        transition.setComments("Field report submitted; field outcome="+reportOutcome);
        return recordDecision(taskId,transition);
    }

    /** Records a district recommendation and moves only to the next permitted workflow stage. */
    public TaskResponse applyDistrictAction(UUID taskId,String officerId,DistrictAction action,String reason) {
        VerificationTask task=findTask(taskId);
        if(task.getStage()!=VerificationStage.DISTRICT_REVIEW || task.isTerminal()) throw new BusinessException("District action requires an open district review task");
        VerificationWorkflow workflow=workflowRepository.findById(task.getWorkflowId()).orElseThrow(()->new NotFoundException("Workflow",task.getWorkflowId()));
        if(action==DistrictAction.RECOMMEND_APPROVAL || action==DistrictAction.RECOMMEND_REJECTION) {
            if(!workflow.hasNextStage() || !VerificationStage.SENIOR_APPROVAL.name().equals(workflow.getStages().get(workflow.getCurrentStageIndex()+1)))
                throw new BusinessException("A district recommendation must proceed to the sanctioning authority stage; configure SENIOR_APPROVAL next");
            RecordDecisionRequest transition=new RecordDecisionRequest();transition.setActorId(officerId);transition.setDecision(Decision.APPROVE);transition.setComments("District recommendation "+action+": "+reason);
            return recordDecision(taskId,transition);
        }
        if(action==DistrictAction.ESCALATE) {
            task.setStatus(TaskStatus.ESCALATED);task.setDecision(Decision.FLAG_FOR_REVIEW);task.setComments(reason);task.getEscalationHistory().add("DISTRICT_ESCALATION:"+LocalDateTime.now()+":"+reason);
            task.setEscalationLevel(task.getEscalationLevel()==EscalationLevel.NONE?EscalationLevel.LEVEL_1:task.getEscalationLevel());return TaskResponse.from(taskRepository.save(task));
        }
        int fieldIndex=workflow.getStages().indexOf(VerificationStage.FIELD_VERIFICATION.name());
        if(fieldIndex<0) throw new BusinessException("The workflow has no field verification stage to reopen");
        boolean activeDuplicate=taskRepository.findByWorkflowId(workflow.getId()).stream().anyMatch(t->t.getStage()==VerificationStage.FIELD_VERIFICATION&&!t.isTerminal());
        if(activeDuplicate) throw new ConflictException("An active field verification task already exists for this workflow");
        task.setStatus(TaskStatus.COMPLETED);task.setDecision(Decision.RETURN_FOR_CORRECTION);task.setCompletedAt(LocalDateTime.now());task.setComments(reason);taskRepository.save(task);
        workflow.setCurrentStageIndex(fieldIndex);workflow.setStatus(TaskStatus.PENDING);workflow.setCompletedAt(null);workflowRepository.save(workflow);
        VerificationTask followup=createTask(workflow,VerificationStage.FIELD_VERIFICATION.name());
        applicationService.updateVerificationState(workflow.getApplicationId(),VerificationStage.FIELD_VERIFICATION.name(),ApplicationStatus.UNDER_VERIFICATION);
        return TaskResponse.from(followup);
    }

    // ── private helpers ──────────────────────────────────────────────────────

    private static void orderUpcomingReviews(List<String> route, int currentIndex) {
        int field = route.indexOf("FIELD_VERIFICATION");
        int district = route.indexOf("DISTRICT_REVIEW");
        if (district > currentIndex && field > district) {
            route.remove(field);
            route.add(district, "FIELD_VERIFICATION");
        }
    }

    private void handleApprove(VerificationWorkflow workflow, VerificationTask task) {
        // Bring unfinished legacy routes into the new sequence before they can grant final approval.
        var route = sanctionRoute(workflow.getStages());
        orderUpcomingReviews(route, workflow.getCurrentStageIndex());
        if (!route.equals(workflow.getStages())) workflow.setStages(route);
        if (!task.getStage().name().equals(workflow.currentStageName()) || !workflow.hasNextStage()) {
            throw new ConflictException("The task does not match the active workflow stage");
        }
        workflow.advanceStage();
        workflowRepository.save(workflow);
        String nextStage = workflow.currentStageName();
        createTask(workflow, nextStage);
        var status = task.getStage()==VerificationStage.SENIOR_APPROVAL ? ApplicationStatus.APPROVED : ApplicationStatus.UNDER_VERIFICATION;
        applicationService.updateVerificationState(workflow.getApplicationId(), nextStage, status);
        log.info("Workflow {} advanced to stage {}", workflow.getId(), nextStage);
    }

    private void handleReject(VerificationWorkflow workflow) {
        cancelPendingTasks(workflow.getId());
        workflow.setStatus(TaskStatus.COMPLETED);
        workflow.setFinalDecision(Decision.REJECT);
        workflow.setCompletedAt(LocalDateTime.now());
        workflowRepository.save(workflow);
        applicationService.updateVerificationState(
                workflow.getApplicationId(), null, ApplicationStatus.REJECTED);
        log.info("Workflow {} completed with REJECTED", workflow.getId());
    }

    private void handleReturn(VerificationWorkflow workflow) {
        cancelPendingTasks(workflow.getId());
        workflow.setStatus(TaskStatus.COMPLETED);
        workflow.setFinalDecision(Decision.RETURN_FOR_CORRECTION);
        workflow.setCompletedAt(LocalDateTime.now());
        workflowRepository.save(workflow);
        applicationService.updateVerificationState(
                workflow.getApplicationId(), null, ApplicationStatus.RETURNED_FOR_CORRECTION);
        log.info("Workflow {} returned for correction", workflow.getId());
    }

    private void cancelPendingTasks(UUID workflowId) {
        List<VerificationTask> tasks = taskRepository.findByWorkflowId(workflowId);
        for (VerificationTask t : tasks) {
            if (!t.isTerminal()) {
                t.setStatus(TaskStatus.CANCELLED);
                t.setCompletedAt(LocalDateTime.now());
                taskRepository.save(t);
            }
        }
    }

    VerificationTask createTask(VerificationWorkflow workflow, String stageName) {
        VerificationStage stage;
        try {
            stage = VerificationStage.valueOf(stageName);
        } catch (IllegalArgumentException e) {
            throw new BusinessException("Unknown verification stage: " + stageName
                    + ". Valid stages: " + List.of(VerificationStage.values()));
        }

        VerificationTask task = VerificationTask.builder()
                .workflowId(workflow.getId())
                .applicationId(workflow.getApplicationId())
                .stage(stage)
                .assignedOfficerId(null)
                .assignedOfficerType(null)
                .assignedAt(null)
                .status(TaskStatus.PENDING)
                .escalationLevel(EscalationLevel.NONE)
                .dueAt(LocalDateTime.now().plusHours(TASK_DUE_HOURS))
                .build();
        VerificationTask saved=taskRepository.save(task);
        if(stage==VerificationStage.FIELD_VERIFICATION&&schemeRequirements!=null&&verificationChecklists!=null) schemeRequirements.findBySchemeIdOrderByRequirementName(workflow.getSchemeId()).forEach(template->verificationChecklists.save(VerificationChecklistItem.builder().taskId(saved.getId()).itemKey(template.getItemKey()).requirementName(template.getRequirementName()).description(template.getDescription()).instructions(template.getInstructions()).mandatory(template.isMandatory()).updatedBy("SYSTEM").updatedAt(LocalDateTime.now()).build()));
        return saved;
    }

    private VerificationTask findTask(UUID taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new NotFoundException("VerificationTask", taskId));
    }

    private WorkflowResponse buildResponse(VerificationWorkflow wf) {
        List<VerificationTask> tasks = taskRepository.findByWorkflowIdOrderByCreatedAtAsc(wf.getId());
        return WorkflowResponse.from(wf, tasks);
    }
}
