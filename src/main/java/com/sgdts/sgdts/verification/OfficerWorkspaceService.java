package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.application.*;
import com.sgdts.sgdts.beneficiary.*;
import com.sgdts.sgdts.documents.*;
import com.sgdts.sgdts.eligibility.*;
import com.sgdts.sgdts.scheme.*;
import com.sgdts.sgdts.security.*;
import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.verification.dto.OfficerWorkspaceDtos.*;
import com.sgdts.sgdts.verification.dto.TaskResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import com.sgdts.sgdts.documents.DocumentFileValidator;
import com.sgdts.sgdts.documents.DocumentAccessService;

@Service @RequiredArgsConstructor @Transactional
public class OfficerWorkspaceService {
    private final VerificationTaskRepository tasks;
    private final ApplicationRepository applications;
    private final BeneficiaryRepository beneficiaries;
    private final SchemeRepository schemes;
    private final EligibilityAssessmentRepository assessments;
    private final ApplicationDocumentRepository documents;
    private final FieldVisitRepository visits;
    private final VerificationChecklistRepository checklists;
    private final VerificationReportRepository reports;
    private final DistrictReviewRepository reviews;
    private final VerificationAuditRepository audits;
    private final OfficerNotificationRepository notifications;
    private final VerificationService verificationService;
    private final VerificationWorkflowRepository workflows;
    private final SchemeVerificationRequirementRepository schemeRequirements;
    private final VerificationEvidenceRepository evidence;
    private final DocumentFileValidator fileValidator;
    private final DocumentAccessService documentAccess;
    private final SanctionOrderRepository sanctionOrders;
    private final BeneficiaryClarificationService clarifications;
    @org.springframework.beans.factory.annotation.Autowired
    private com.sgdts.sgdts.audit.OperationalAuditService operationalAudit;

    @Transactional(readOnly=true)
    public Page<QueueItem> queue(AccountPrincipal actor, String status, String applicationRef, String beneficiaryName,
            String schemeName, String location, LocalDateTime fromDate, LocalDateTime toDate,
            LocalDateTime dueBefore, String priority, int page, int size, String sort) {
        requireOfficer(actor);
        if(page<0 || size<1 || size>100) throw new BusinessException("Page must be non-negative and size must be 1–100");
        TaskStatus taskStatus=null;
        if(status!=null && !status.isBlank()) try { taskStatus=TaskStatus.valueOf(status.trim().toUpperCase(Locale.ROOT)); }
            catch(IllegalArgumentException e){throw new BusinessException("Unknown task status");}
        String normalizedPriority=priority==null||priority.isBlank()?null:priority.trim().toUpperCase(Locale.ROOT);
        if(normalizedPriority!=null&&!Set.of("OVERDUE","ESCALATED","NORMAL").contains(normalizedPriority)) throw new BusinessException("Priority must be OVERDUE, ESCALATED, or NORMAL");
        String sortField=switch(sort==null?"deadline":sort.toLowerCase(Locale.ROOT)){case "deadline"->"dueAt";case "assigned"->"assignedAt";case "submitted"->"createdAt";default->throw new BusinessException("Sort must be deadline, assigned, or submitted");};
        Pageable pageable=PageRequest.of(page,size,Sort.by(Sort.Direction.ASC,sortField));
        VerificationStage roleStage=switch(actor.role()){case FIELD_VERIFICATION_OFFICER->VerificationStage.FIELD_VERIFICATION;case DISTRICT_OFFICER->VerificationStage.DISTRICT_REVIEW;case SANCTIONING_OFFICER->VerificationStage.SENIOR_APPROVAL;case FINANCE_OFFICER->VerificationStage.FINANCE_REVIEW;default->null;};
        boolean coordinator=actor.role()==SgdtsRole.FIELD_OFFICER;
        return tasks.searchAssigned(actor.officerId(),coordinator,status==null,taskStatus,roleStage,blank(applicationRef),blank(beneficiaryName),blank(schemeName),blank(location),fromDate,toDate,dueBefore,normalizedPriority,LocalDateTime.now(),pageable).map(this::queueItem);
    }

    @Transactional(readOnly=true)
    public WorkspaceDetail detail(UUID taskId, AccountPrincipal actor) {
        VerificationTask task=requireAssigned(taskId,actor);
        GrantApplication app=applications.findById(task.getApplicationId()).orElseThrow(()->new NotFoundException("Application",task.getApplicationId()));
        Beneficiary beneficiary=beneficiaries.findById(app.getBeneficiaryId()).orElseThrow(()->new NotFoundException("Beneficiary",app.getBeneficiaryId()));
        Scheme scheme=schemes.findById(app.getSchemeId()).orElseThrow(()->new NotFoundException("Scheme",app.getSchemeId()));
        EligibilityAssessment assessment=assessments.findByApplicationId(app.getId()).orElse(null);
        List<VerificationTask> workflowTasks=workflows.findByApplicationId(app.getId()).map(w->tasks.findByWorkflowIdOrderByCreatedAtAsc(w.getId())).orElse(List.of(task));
        List<UUID> workflowTaskIds=workflowTasks.stream().map(VerificationTask::getId).toList();
        List<ChecklistItemView> checklistViews=workflowTaskIds.stream().flatMap(id->checklists.findByTaskIdOrderByRequirementName(id).stream()).map(OfficerWorkspaceService::checklistView).toList();
        List<VisitView> visitViews=workflowTaskIds.stream().flatMap(id->visits.findByTaskIdOrderByScheduledAtDesc(id).stream()).map(OfficerWorkspaceService::visitView).toList();
        List<ReportView> reportViews=workflowTaskIds.stream().flatMap(id->reports.findByTaskIdOrderByReportVersionDesc(id).stream()).map(OfficerWorkspaceService::reportView).toList();
        List<EvidenceView> evidenceViews=workflowTaskIds.stream().flatMap(id->evidence.findByTaskIdOrderByUploadedAtDesc(id).stream()).map(OfficerWorkspaceService::evidenceView).toList();
        return new WorkspaceDetail(TaskResponse.from(task),app.getReferenceNumber(),beneficiary.getFullName(),beneficiary.getId(),beneficiary.getPhone(),beneficiary.getAddress(),beneficiary.getDistrict(),beneficiary.getState(),scheme.getName(),scheme.getDescription(),app.getStatus().name(),app.getRequestedAmount().toPlainString(),assessment==null?null:assessment.getNormalizedScore().toPlainString(),assessment==null?null:assessment.getOutcome().name(),assessment==null?null:assessment.getAssessmentDetails(),documents.findByApplicationIdOrderByUploadedAtDesc(app.getId()).stream().filter(d->documentAccess.categoryVisible(d.getDocumentType(),actor)).map(d->new DocumentView(d.getId(),d.getDocumentGroupId(),d.getVersionNumber(),d.isCurrentVersion(),d.getSha256(),d.getReviewStatus().name(),d.getReviewedBy(),d.getReviewedAt(),d.getRejectionReason(),d.getDocumentType(),d.getFileName(),d.getContentType(),d.getFileSize(),d.getNotes(),d.getUploadedAt())).toList(),evidenceViews,checklistViews,visitViews,reportViews,reviews.findByApplicationIdOrderByRecordedAtDesc(app.getId()).stream().map(OfficerWorkspaceService::reviewView).toList(),audits.findByApplicationIdOrderByOccurredAtDesc(app.getId()).stream().map(OfficerWorkspaceService::auditView).toList());
    }

    public VisitView recordVisit(UUID taskId, AccountPrincipal actor, VisitRequest request) {
        VerificationTask task=requireTaskRole(taskId,actor,SgdtsRole.FIELD_VERIFICATION_OFFICER);
        if(task.getStage()!=VerificationStage.FIELD_VERIFICATION) throw new BusinessException("Field visits are recorded only against field verification tasks");
        if(request.scheduledAt()==null || request.location()==null || request.location().isBlank()) throw new BusinessException("Visit date/time and location are required");
        VisitStatus status=request.status()==null?VisitStatus.SCHEDULED:request.status();
        if(status==VisitStatus.COMPLETED && (request.observations()==null||request.observations().isBlank())) throw new BusinessException("Completed visits require recorded observations");
        if(request.documentsPhysicallyVerified()&&!request.beneficiaryAvailable()) throw new BusinessException("Documents cannot be recorded as physically verified when the beneficiary was unavailable");
        validateEvidenceReferences(taskId,task.getApplicationId(),request.evidenceReferences());
        FieldVisit visit=visits.save(FieldVisit.builder().taskId(taskId).applicationId(task.getApplicationId()).officerId(actor.officerId()).scheduledAt(request.scheduledAt()).location(request.location().trim()).status(status).observations(request.observations()).beneficiaryAvailable(request.beneficiaryAvailable()).documentsPhysicallyVerified(request.documentsPhysicallyVerified()).evidenceReferences(request.evidenceReferences()).followUpRequirements(request.followUpRequirements()).recordedAt(status==VisitStatus.SCHEDULED?null:LocalDateTime.now()).build());
        audit(task,actor,"FIELD_VISIT_"+status,"FIELD_VISIT",visit.getId(),request.followUpRequirements(),"Visit record saved");
        return visitView(visit);
    }

    public EvidenceView uploadEvidence(UUID taskId,AccountPrincipal actor,String evidenceType,String notes,MultipartFile file){
        VerificationTask task=requireTaskRole(taskId,actor,SgdtsRole.FIELD_VERIFICATION_OFFICER);
        if(task.getStage()!=VerificationStage.FIELD_VERIFICATION||task.isTerminal())throw new BusinessException("Evidence can be attached only to an open field verification task");
        if(file==null||file.isEmpty())throw new BusinessException("Choose an evidence file to upload");
        if(file.getSize()>10L*1024*1024)throw new BusinessException("Evidence files must be 10 MB or smaller");
        try{var validated=fileValidator.validate(file.getOriginalFilename(),file.getContentType(),file.getBytes());VerificationEvidence saved=evidence.save(VerificationEvidence.builder().taskId(taskId).applicationId(task.getApplicationId()).officerId(actor.officerId()).evidenceType(evidenceType==null||evidenceType.isBlank()?"Field evidence":evidenceType.trim()).fileName(validated.fileName()).contentType(validated.contentType()).fileSize(validated.bytes().length).content(validated.bytes()).notes(notes).build());audit(task,actor,"FIELD_EVIDENCE_UPLOADED","VERIFICATION_EVIDENCE",saved.getId(),notes,"Evidence stored");return evidenceView(saved);}catch(IOException e){throw new BusinessException("Could not read the evidence file");}
    }

    @Transactional(readOnly=true)
    public VerificationEvidence getEvidence(UUID taskId,UUID evidenceId,AccountPrincipal actor){
        requireOfficer(actor);
        VerificationTask referenced=findTask(taskId);
        VerificationEvidence file=evidence.findByIdAndTaskId(evidenceId,taskId).orElseThrow(()->new NotFoundException("Verification evidence",evidenceId));
        if(!file.getApplicationId().equals(referenced.getApplicationId()))throw new AccessDeniedException("Evidence is outside the assigned application");
        List<VerificationTask> caseTasks=tasks.findByWorkflowIdOrderByCreatedAtAsc(referenced.getWorkflowId());
        boolean assignedInWorkflow=caseTasks.stream().anyMatch(t->t.getAssignedOfficerId()!=null&&t.getAssignedOfficerId().equalsIgnoreCase(actor.officerId()));
        boolean coordinatedCase=actor.role()==SgdtsRole.FIELD_OFFICER&&caseTasks.stream().anyMatch(t->t.getStage()==VerificationStage.INITIAL_REVIEW&&t.getStatus()==TaskStatus.COMPLETED&&t.getDecision()==Decision.APPROVE&&actor.officerId().equalsIgnoreCase(t.getAssignedOfficerId()));
        if(!assignedInWorkflow&&!coordinatedCase)throw new AccessDeniedException("Evidence is not part of an application assigned to the authenticated officer");
        return file;
    }

    public ChecklistItemView configureChecklist(UUID taskId, String itemKey, AccountPrincipal actor, ChecklistUpdateRequest request) {
        if(actor==null||actor.role()!=SgdtsRole.ADMINISTRATOR) throw new AccessDeniedException("Only administrators may configure checklist requirements");
        VerificationTask task=findTask(taskId);
        if(itemKey==null||!itemKey.matches("[A-Za-z0-9_-]{2,80}")) throw new BusinessException("Checklist key must contain 2–80 letters, numbers, underscores or hyphens");
        if(request.requirementName()==null||request.requirementName().isBlank()) throw new BusinessException("Requirement name is required");
        UUID schemeId=applications.findById(task.getApplicationId()).orElseThrow().getSchemeId();
        SchemeVerificationRequirement template=schemeRequirements.findBySchemeIdAndItemKey(schemeId,itemKey).orElseGet(()->SchemeVerificationRequirement.builder().schemeId(schemeId).itemKey(itemKey).configuredBy(actor.email()).build());
        template.setRequirementName(request.requirementName().trim());template.setDescription(request.description());template.setInstructions(request.instructions());template.setMandatory(request.mandatory());template.setConfiguredBy(actor.email());template.setUpdatedAt(LocalDateTime.now());schemeRequirements.save(template);
        var item=checklists.findByTaskIdAndItemKey(taskId,itemKey).orElseGet(()->VerificationChecklistItem.builder().taskId(taskId).itemKey(itemKey).updatedBy(actor.officerId()==null?actor.email():actor.officerId()).build());
        if(item.getResult()!=null) throw new ConflictException("A checklist item with recorded findings cannot be reconfigured");
        item.setRequirementName(request.requirementName().trim());item.setDescription(request.description());item.setInstructions(request.instructions());item.setMandatory(request.mandatory());item.setUpdatedAt(LocalDateTime.now());
        var saved=checklists.save(item);audit(task,actor,"CHECKLIST_CONFIGURED","CHECKLIST",saved.getId(),null,"Checklist definition saved");return checklistView(saved);
    }

    public ChecklistItemView updateChecklistResult(UUID taskId,String itemKey,AccountPrincipal actor,ChecklistUpdateRequest request) {
        VerificationTask task=requireTaskRole(taskId,actor,SgdtsRole.FIELD_VERIFICATION_OFFICER);
        if(task.getStage()!=VerificationStage.FIELD_VERIFICATION) throw new BusinessException("Checklist findings require a field verification task");
        VerificationChecklistItem item=checklists.findByTaskIdAndItemKey(taskId,itemKey).orElseThrow(()->new NotFoundException("Checklist item",itemKey));
        if(task.isTerminal()) throw new ConflictException("Completed task checklist is immutable");
        validateEvidenceReferences(taskId,task.getApplicationId(),request.evidenceReference());
        item.setResult(request.result());item.setOfficerRemarks(request.officerRemarks());item.setEvidenceReference(request.evidenceReference());item.setUpdatedBy(actor.officerId());item.setUpdatedAt(LocalDateTime.now());item.setVerifiedAt(request.result()==null?null:LocalDateTime.now());
        var saved=checklists.save(item);audit(task,actor,"CHECKLIST_RESULT_RECORDED","CHECKLIST",saved.getId(),request.officerRemarks(),String.valueOf(request.result()));return checklistView(saved);
    }

    public ReportView submitReport(UUID taskId, AccountPrincipal actor, ReportRequest request) {
        VerificationTask task=requireTaskRole(taskId,actor,SgdtsRole.FIELD_VERIFICATION_OFFICER);
        if(task.getStage()!=VerificationStage.FIELD_VERIFICATION) throw new BusinessException("Verification reports require a field verification task");
        if(task.isTerminal()) throw new ConflictException("This task is already closed");
        if(request.outcome()==null||request.findings()==null||request.findings().isBlank()||!request.officerDeclaration()) throw new BusinessException("Outcome, findings and officer declaration are required");
        List<VerificationChecklistItem> items=checklists.findByTaskIdOrderByRequirementName(taskId);
        if(items.isEmpty()) throw new BusinessException("A verification checklist must be configured before report submission");
        if(items.stream().anyMatch(i->i.isMandatory()&&i.getResult()==null)) throw new BusinessException("Complete every mandatory checklist item before submitting the report");
        if(visits.findByTaskIdOrderByScheduledAtDesc(taskId).stream().noneMatch(v->v.getStatus()!=VisitStatus.SCHEDULED&&v.getStatus()!=VisitStatus.CANCELLED)) throw new BusinessException("Record a field visit outcome before submitting the report");
        validateEvidenceReferences(taskId,task.getApplicationId(),request.evidenceReferences());
        int version=reports.findFirstByApplicationIdOrderBySubmittedAtDesc(task.getApplicationId()).map(VerificationReport::getReportVersion).orElse(0)+1;
        VerificationReport report=reports.save(VerificationReport.builder().taskId(taskId).applicationId(task.getApplicationId()).beneficiaryId(applications.getReferenceById(task.getApplicationId()).getBeneficiaryId()).reportVersion(version).submittedBy(actor.officerId()).outcome(request.outcome()).findings(request.findings().trim()).observations(request.observations()).documentVerificationResults(request.documentVerificationResults()).evidenceReferences(request.evidenceReferences()).recommendation(request.recommendation()).additionalInformationRequired(request.additionalInformationRequired()).officerDeclaration(true).build());
        audit(task,actor,"REPORT_SUBMITTED","VERIFICATION_REPORT",report.getId(),request.findings(),request.outcome().name());
        verificationService.completeFieldReport(taskId,actor.officerId(),request.outcome().name());
        notifyDistrict(task,request.outcome());return reportView(report);
    }

    public ReviewView districtDecision(UUID taskId, AccountPrincipal actor, DistrictDecisionRequest request) {
        VerificationTask task=requireTaskRole(taskId,actor,SgdtsRole.DISTRICT_OFFICER);
        if(task.getStage()!=VerificationStage.DISTRICT_REVIEW) throw new BusinessException("District decisions require a district review task");
        if(request.action()==null||request.reason()==null||request.reason().isBlank()) throw new BusinessException("A district action and reason are required");
        VerificationReport report=reports.findById(request.reportId()).orElseThrow(()->new NotFoundException("Verification report",request.reportId()));
        if(!report.getApplicationId().equals(task.getApplicationId())) throw new AccessDeniedException("The report does not belong to this assigned application");
        if(actor.officerId().equalsIgnoreCase(report.getSubmittedBy())) throw new AccessDeniedException("An officer cannot review their own verification report");
        DistrictReviewDecision decision=reviews.save(DistrictReviewDecision.builder().taskId(taskId).applicationId(task.getApplicationId()).reportId(report.getId()).reviewerOfficerId(actor.officerId()).action(request.action()).reason(request.reason().trim()).build());
        var next = verificationService.applyDistrictAction(taskId,actor.officerId(),request.action(),request.reason().trim());
        if (request.action() == DistrictAction.RETURN_FOR_CLARIFICATION || request.action() == DistrictAction.REQUEST_ADDITIONAL_DOCUMENTS
                || request.action() == DistrictAction.REQUEST_FIELD_VERIFICATION && request.beneficiaryInstructions() != null
                    && !request.beneficiaryInstructions().isBlank()) {
            String instructions = request.action() == DistrictAction.REQUEST_ADDITIONAL_DOCUMENTS
                    ? "Upload additional supporting evidence for this application and explain what it shows."
                    : "Provide clarification about the details submitted with your application.";
            clarifications.issue(task, tasks.findById(next.getId()).orElseThrow(), request.action().name(),
                    request.beneficiaryInstructions() == null || request.beneficiaryInstructions().isBlank()
                            ? instructions : request.beneficiaryInstructions().trim());
        }
        audit(task,actor,"DISTRICT_"+request.action().name(),"DISTRICT_REVIEW",decision.getId(),request.reason(),"Recommendation recorded; final sanction decision remains separate");
        tasks.findByWorkflowIdAndStageAndStatusIn(task.getWorkflowId(),VerificationStage.FIELD_VERIFICATION,List.of(TaskStatus.PENDING,TaskStatus.ESCALATED)).stream().filter(t->t.getAssignedOfficerId()!=null).forEach(t->notifications.save(OfficerNotification.builder().officerId(t.getAssignedOfficerId()).eventType(request.action().name()).message("District review requires follow-up on an assigned case").applicationId(task.getApplicationId()).taskId(t.getId()).build()));
        notifications.save(OfficerNotification.builder().officerId(report.getSubmittedBy()).eventType("DISTRICT_DECISION").message("A district recommendation was recorded for your submitted field report").applicationId(task.getApplicationId()).taskId(report.getTaskId()).build());
        return reviewView(decision);
    }

    @Transactional(readOnly=true)
    public Page<NotificationView> inbox(AccountPrincipal actor,Pageable pageable) {
        requireOfficer(actor);return notifications.findByOfficerIdOrderByCreatedAtDesc(actor.officerId(),pageable).map(n->new NotificationView(n.getId(),n.getEventType(),n.getMessage(),n.getApplicationId(),n.getTaskId(),n.isRead(),n.getCreatedAt()));
    }

    @Transactional(readOnly=true)
    public DashboardMetrics dashboard(AccountPrincipal actor){
        requireOfficer(actor);
        VerificationStage roleStage=switch(actor.role()){case FIELD_VERIFICATION_OFFICER->VerificationStage.FIELD_VERIFICATION;case DISTRICT_OFFICER->VerificationStage.DISTRICT_REVIEW;case SANCTIONING_OFFICER->VerificationStage.SENIOR_APPROVAL;case FINANCE_OFFICER->VerificationStage.FINANCE_REVIEW;default->null;};
        List<VerificationTask> mine=tasks.searchAssigned(actor.officerId(),actor.role()==SgdtsRole.FIELD_OFFICER,
                false,null,roleStage,null,null,null,null,null,null,null,null,LocalDateTime.now(),Pageable.unpaged()).getContent();
        LocalDateTime now=LocalDateTime.now();
        long pending=mine.stream().filter(t->t.getStatus()==TaskStatus.PENDING).count();
        long completed=mine.stream().filter(t->t.getStatus()==TaskStatus.COMPLETED).count();
        long overdue=mine.stream().filter(t->!t.isTerminal()&&t.getDueAt()!=null&&t.getDueAt().isBefore(now)).count();
        long escalated=mine.stream().filter(t->t.getStatus()==TaskStatus.ESCALATED).count();
        long districtQueue=mine.stream().filter(t->t.getStage()==VerificationStage.DISTRICT_REVIEW&&(t.getStatus()==TaskStatus.PENDING||t.getStatus()==TaskStatus.ESCALATED)).count();
        List<DistrictReviewDecision> decisions=reviews.findByReviewerOfficerIdOrderByRecordedAtDesc(actor.officerId());
        long clarifications=decisions.stream().filter(d->d.getAction()==DistrictAction.RETURN_FOR_CLARIFICATION||d.getAction()==DistrictAction.REQUEST_ADDITIONAL_DOCUMENTS||d.getAction()==DistrictAction.REQUEST_FIELD_VERIFICATION).map(DistrictReviewDecision::getApplicationId).distinct().count();
        long recommendedApproval=decisions.stream().filter(d->d.getAction()==DistrictAction.RECOMMEND_APPROVAL).map(DistrictReviewDecision::getApplicationId).distinct().count();
        long recommendedRejection=decisions.stream().filter(d->d.getAction()==DistrictAction.RECOMMEND_REJECTION).map(DistrictReviewDecision::getApplicationId).distinct().count();
        double average=mine.stream().filter(t->t.getStatus()==TaskStatus.COMPLETED&&t.getAssignedAt()!=null&&t.getCompletedAt()!=null).mapToLong(t->java.time.Duration.between(t.getAssignedAt(),t.getCompletedAt()).toMinutes()).average().orElse(0)/60d;
        return new DashboardMetrics(mine.stream().map(VerificationTask::getApplicationId).distinct().count(),pending,completed,overdue,escalated,districtQueue,clarifications,recommendedApproval,recommendedRejection,average);
    }

    @Transactional(readOnly=true)
    public List<AuditView> history(UUID taskId,AccountPrincipal actor) {
        VerificationTask task=requireAssigned(taskId,actor);return audits.findByTaskIdOrderByOccurredAtDesc(task.getId()).stream().map(OfficerWorkspaceService::auditView).toList();
    }

    public NotificationView markNotificationRead(UUID notificationId,AccountPrincipal actor){requireOfficer(actor);OfficerNotification n=notifications.findById(notificationId).orElseThrow(()->new NotFoundException("Officer notification",notificationId));if(!n.getOfficerId().equalsIgnoreCase(actor.officerId()))throw new AccessDeniedException("This notification belongs to another officer");n.setRead(true);if(n.getReadAt()==null)n.setReadAt(LocalDateTime.now());n=notifications.save(n);return new NotificationView(n.getId(),n.getEventType(),n.getMessage(),n.getApplicationId(),n.getTaskId(),n.isRead(),n.getCreatedAt());}

    private QueueItem queueItem(VerificationTask t){var a=applications.findById(t.getApplicationId()).orElseThrow();var b=beneficiaries.findById(a.getBeneficiaryId()).orElseThrow();var s=schemes.findById(a.getSchemeId()).orElseThrow();String priority=t.getDueAt()!=null&&t.getDueAt().isBefore(LocalDateTime.now())?"OVERDUE":t.getStatus()==TaskStatus.ESCALATED?"ESCALATED":"NORMAL";return new QueueItem(t.getId(),a.getId(),a.getReferenceNumber(),b.getFullName(),s.getName(),b.getDistrict(),b.getState(),t.getStage(),t.getStatus(),t.getAssignedAt(),t.getDueAt(),priority,a.getSubmittedAt(),a.getRequestedAmount(),assessments.findByApplicationId(a.getId()).map(EligibilityAssessment::getNormalizedScore).orElse(null));}
    private VerificationTask requireTaskRole(UUID id,AccountPrincipal actor,SgdtsRole role){if(actor==null||actor.role()!=role)throw new AccessDeniedException("This officer role is not authorized for the operation");return requireAssigned(id,actor);}
    private VerificationTask requireAssigned(UUID id,AccountPrincipal actor){requireOfficer(actor);VerificationTask t=findTask(id);
        if (actor.role()==SgdtsRole.FINANCE_OFFICER && (t.getStage()!=VerificationStage.FINANCE_REVIEW || !sanctionOrders.existsByApplicationId(t.getApplicationId())))
            throw new AccessDeniedException("Finance review requires an assigned sanctioned case");
        if (actor.role()==SgdtsRole.SANCTIONING_OFFICER && t.getStage()!=VerificationStage.SENIOR_APPROVAL)
            throw new AccessDeniedException("Sanction review requires an assigned sanction task");
        boolean directlyAssigned=t.getAssignedOfficerId()!=null&&t.getAssignedOfficerId().equalsIgnoreCase(actor.officerId());boolean coordinatorCase=actor.role()==SgdtsRole.FIELD_OFFICER&&t.getStage()==VerificationStage.FIELD_VERIFICATION&&tasks.findByWorkflowIdOrderByCreatedAtAsc(t.getWorkflowId()).stream().anyMatch(previous->previous.getStage()==VerificationStage.INITIAL_REVIEW&&previous.getStatus()==TaskStatus.COMPLETED&&previous.getDecision()==Decision.APPROVE&&actor.officerId().equalsIgnoreCase(previous.getAssignedOfficerId()));if(!directlyAssigned&&!coordinatorCase)throw new AccessDeniedException("This task is not assigned to the authenticated officer or their coordinated case");return t;}
    private void requireOfficer(AccountPrincipal actor){if(actor==null||actor.officerId()==null||actor.officerId().isBlank()||!isOfficer(actor.role()))throw new AccessDeniedException("An authenticated officer identity is required");}
    private boolean isOfficer(SgdtsRole r){return r==SgdtsRole.FIELD_OFFICER||r==SgdtsRole.FIELD_VERIFICATION_OFFICER||r==SgdtsRole.DISTRICT_OFFICER||r==SgdtsRole.SANCTIONING_OFFICER||r==SgdtsRole.FINANCE_OFFICER;}
    private VerificationTask findTask(UUID id){return tasks.findById(id).orElseThrow(()->new NotFoundException("Verification task",id));}
    private void audit(VerificationTask t,AccountPrincipal p,String action,String type,UUID resource,String reason,String outcome){
        audits.save(VerificationAuditEvent.builder().taskId(t.getId()).applicationId(t.getApplicationId()).actorId(p.officerId()==null?p.email():p.officerId()).actorRole(p.role().name()).action(action).resourceType(type).resourceId(resource).reason(reason).outcome(outcome).build());
        if (operationalAudit != null) operationalAudit.record(p, action, type, resource, t.getApplicationId(),
                null, "SUCCESS", null);
    }
    private void notifyDistrict(VerificationTask task,VerificationReportOutcome outcome){tasks.findByWorkflowIdAndStageAndStatusIn(task.getWorkflowId(),VerificationStage.DISTRICT_REVIEW,List.of(TaskStatus.PENDING,TaskStatus.ESCALATED)).stream().filter(t->t.getAssignedOfficerId()!=null).forEach(t->notifications.save(OfficerNotification.builder().officerId(t.getAssignedOfficerId()).eventType("VERIFICATION_REPORT_SUBMITTED").message("A field verification report is ready for your assigned case: "+outcome).applicationId(task.getApplicationId()).taskId(t.getId()).build()));}
    private void validateEvidenceReferences(UUID taskId,UUID applicationId,String refs){if(refs==null||refs.isBlank())return;Set<UUID> workflowTaskIds=tasks.findByWorkflowIdOrderByCreatedAtAsc(findTask(taskId).getWorkflowId()).stream().map(VerificationTask::getId).collect(java.util.stream.Collectors.toSet());for(String part:refs.split("[,\\n]")){String raw=part.trim();if(raw.isEmpty())continue;UUID id;try{id=UUID.fromString(raw);}catch(IllegalArgumentException e){throw new BusinessException("Evidence references must be uploaded evidence or document IDs");}boolean workflowEvidence=evidence.findById(id).filter(file->file.getApplicationId().equals(applicationId)&&workflowTaskIds.contains(file.getTaskId())).isPresent();boolean beneficiaryDocument=documents.findById(id).filter(d->d.getApplicationId().equals(applicationId)).isPresent();if(!workflowEvidence&&!beneficiaryDocument)throw new BusinessException("Evidence reference is not attached to this assigned application");}}
    private static String blank(String x){return x==null||x.isBlank()?null:x.trim();}
    private static ChecklistItemView checklistView(VerificationChecklistItem i){return new ChecklistItemView(i.getId(),i.getItemKey(),i.getRequirementName(),i.getDescription(),i.getInstructions(),i.isMandatory(),i.getResult(),i.getOfficerRemarks(),i.getEvidenceReference(),i.getVerifiedAt(),i.getUpdatedBy());}
    private static VisitView visitView(FieldVisit v){return new VisitView(v.getId(),v.getTaskId(),v.getOfficerId(),v.getScheduledAt(),v.getLocation(),v.getStatus(),v.getObservations(),v.isBeneficiaryAvailable(),v.isDocumentsPhysicallyVerified(),v.getEvidenceReferences(),v.getFollowUpRequirements(),v.getRecordedAt());}
    private static ReportView reportView(VerificationReport r){return new ReportView(r.getId(),r.getTaskId(),r.getApplicationId(),r.getBeneficiaryId(),r.getReportVersion(),r.getSubmittedBy(),r.getOutcome(),r.getFindings(),r.getObservations(),r.getDocumentVerificationResults(),r.getEvidenceReferences(),r.getRecommendation(),r.getAdditionalInformationRequired(),r.getSubmittedAt());}
    private static ReviewView reviewView(DistrictReviewDecision r){return new ReviewView(r.getId(),r.getTaskId(),r.getApplicationId(),r.getReportId(),r.getReviewerOfficerId(),r.getAction(),r.getReason(),r.getRecordedAt());}
    private static AuditView auditView(VerificationAuditEvent e){return new AuditView(e.getId(),e.getTaskId(),e.getApplicationId(),e.getActorId(),e.getActorRole(),e.getAction(),e.getResourceType(),e.getResourceId(),e.getReason(),e.getOutcome(),e.getOccurredAt());}
    private static EvidenceView evidenceView(VerificationEvidence e){return new EvidenceView(e.getId(),e.getTaskId(),e.getOfficerId(),e.getEvidenceType(),e.getFileName(),e.getContentType(),e.getFileSize(),e.getNotes(),e.getUploadedAt());}
}
