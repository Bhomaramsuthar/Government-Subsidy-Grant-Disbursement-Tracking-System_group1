package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.application.ApplicationService;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.compliance.dto.ComplianceRequirementResponse;
import com.sgdts.sgdts.compliance.dto.CreateComplianceRequirementRequest;
import com.sgdts.sgdts.compliance.dto.SubmitComplianceRequest;
import com.sgdts.sgdts.compliance.dto.VerifyComplianceRequest;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.SgdtsRole;
import com.sgdts.sgdts.documents.ApplicationDocumentRepository;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.scheme.SchemeRepository;
import com.sgdts.sgdts.disbursement.DisbursementStageRepository;
import com.sgdts.sgdts.disbursement.DisbursementPlanRepository;
import com.sgdts.sgdts.compliance.dto.SchemeComplianceConfigurationRequest;
import org.springframework.security.access.AccessDeniedException;
import com.sgdts.sgdts.common.ConflictException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class ComplianceService {

    private final ComplianceRequirementRepository requirementRepository;
    private final ApplicationService applicationService;
    private final NonComplianceService nonComplianceService;
    private final Clock clock;
    private final ApplicationDocumentRepository documents;
    private final OperationalAuditService audit;
    private final SchemeRepository schemes;
    private final SchemeComplianceRequirementRepository templates;
    private final DisbursementStageRepository stages;
    private final DisbursementPlanRepository plans;
    private final com.sgdts.sgdts.documents.DocumentAccessService documentAccess;
    private final com.sgdts.sgdts.notification.BeneficiaryNotificationService notifications;
    private final com.sgdts.sgdts.security.ApplicationAccessService applicationAccess;

    private static final List<ComplianceStatus> SATISFIED_OR_TERMINAL_STATUSES = List.of(
            ComplianceStatus.VERIFIED,
            ComplianceStatus.WAIVED
    );

    public ComplianceRequirementResponse createRequirement(CreateComplianceRequirementRequest request,AccountPrincipal actor) {
        if(actor==null||actor.role()!=SgdtsRole.ADMINISTRATOR)throw new AccessDeniedException("Only an administrator may create compliance requirements");
        GrantApplication app = applicationService.findApplication(request.getApplicationId());
        if (request.getStageId() != null) {
            var stage = stages.findById(request.getStageId())
                    .orElseThrow(() -> new NotFoundException("DisbursementStage", request.getStageId()));
            var plan = plans.lockById(stage.getPlanId())
                    .orElseThrow(() -> new NotFoundException("DisbursementPlan", stage.getPlanId()));
            if (!plan.getApplicationId().equals(app.getId())) {
                throw new BusinessException("The stage belongs to another application");
            }
        }

        ComplianceRequirement requirement = ComplianceRequirement.builder()
                .applicationId(request.getApplicationId())
                .stageId(request.getStageId())
                .requirementType(request.getRequirementType())
                .description(request.getDescription())
                .dueDate(request.getDueDate())
                .mandatory(request.getMandatory() != null ? request.getMandatory() : true)
                .status(ComplianceStatus.PENDING)
                .remarks(request.getRemarks())
                .build();

        requirement.setSchemeId(app.getSchemeId());requirement.setBeneficiaryId(app.getBeneficiaryId());requirement.setSchemeConfigVersion(app.getSchemeConfigVersion());requirement.setTitle(request.getTitle()==null||request.getTitle().isBlank()?request.getDescription():request.getTitle().trim());requirement.setSubmissionInstructions(request.getSubmissionInstructions());requirement.setRequiredDocumentTypes(request.getRequiredDocumentTypes());requirement.setStageName(request.getStageName());
        ComplianceRequirement saved = requirementRepository.save(requirement);
        audit.record(actor,"COMPLIANCE_REQUIREMENT_CREATED","COMPLIANCE_REQUIREMENT",saved.getId(),saved.getApplicationId(),request.getRemarks(),"SUCCESS","mandatory="+saved.isMandatory()+"; status=PENDING");
        log.info("Created ComplianceRequirement id={} for application={}", saved.getId(), saved.getApplicationId());
        return ComplianceRequirementResponse.from(saved);
    }

    public List<SchemeComplianceRequirement> configureScheme(UUID schemeId,SchemeComplianceConfigurationRequest request,AccountPrincipal actor){
        if(actor==null||actor.role()!=SgdtsRole.ADMINISTRATOR)throw new AccessDeniedException("Only an administrator may configure scheme compliance");
        var scheme=schemes.findById(schemeId).orElseThrow(()->new NotFoundException("Scheme",schemeId));
        if(request==null||request.requirements()==null||request.requirements().isEmpty())throw new BusinessException("At least one compliance requirement must be configured");
        var keys=request.requirements().stream().map(r->r.itemKey().trim().toUpperCase(java.util.Locale.ROOT)).toList();if(keys.stream().distinct().count()!=keys.size())throw new BusinessException("Requirement keys must be unique within a scheme configuration");
        schemes.bumpComplianceConfigurationVersion(schemeId);int version=schemes.findById(schemeId).orElseThrow().getConfigVersion();
        List<SchemeComplianceRequirement> result=request.requirements().stream().map(r->{
            if(r.dueDaysAfterSubmission()<0||r.dueDaysAfterSubmission()>3650)throw new BusinessException("Due date rule must be between 0 and 3650 days");
            return templates.save(SchemeComplianceRequirement.builder().schemeId(schemeId).schemeConfigVersion(version).itemKey(r.itemKey().trim().toUpperCase(java.util.Locale.ROOT)).requirementType(r.requirementType()).title(r.title().trim()).description(r.description()).submissionInstructions(r.submissionInstructions()).mandatory(r.mandatory()).active(!Boolean.FALSE.equals(r.active())).dueDaysAfterSubmission(r.dueDaysAfterSubmission()).requiredDocumentTypes(r.requiredDocumentTypes()).stageName(r.stageName()==null||r.stageName().isBlank()?null:r.stageName().trim()).configuredBy(actor.email()).build());
        }).toList();
        audit.record(actor,"SCHEME_COMPLIANCE_CONFIGURED","SCHEME",schemeId,null,"New versioned compliance rules created","SUCCESS","schemeConfigVersion="+version+"; count="+result.size());return result;
    }

    @Transactional(readOnly=true) public List<SchemeComplianceRequirement> schemeConfiguration(UUID schemeId){var scheme=schemes.findById(schemeId).orElseThrow(()->new NotFoundException("Scheme",schemeId));return templates.findBySchemeIdAndSchemeConfigVersionOrderByTitle(schemeId,scheme.getConfigVersion());}

    public int instantiateForApplication(UUID applicationId){
        GrantApplication app=applicationService.findApplication(applicationId);List<SchemeComplianceRequirement> configured=templates.findBySchemeIdAndSchemeConfigVersionOrderByTitle(app.getSchemeId(),app.getSchemeConfigVersion());
        int created=0;LocalDate submitted=app.getSubmittedAt()==null?LocalDate.now(clock):app.getSubmittedAt().toLocalDate();
        for(SchemeComplianceRequirement template:configured){if(!template.isActive() || requirementRepository.existsByApplicationIdAndTemplateId(applicationId,template.getId()))continue;
            ComplianceRequirement req=requirementRepository.save(ComplianceRequirement.builder().applicationId(applicationId).beneficiaryId(app.getBeneficiaryId()).schemeId(app.getSchemeId()).schemeConfigVersion(app.getSchemeConfigVersion()).templateId(template.getId()).title(template.getTitle()).description(template.getDescription()==null?template.getTitle():template.getDescription()).submissionInstructions(template.getSubmissionInstructions()).requiredDocumentTypes(template.getRequiredDocumentTypes()).stageName(template.getStageName()).requirementType(template.getRequirementType()).dueDate(submitted.plusDays(template.getDueDaysAfterSubmission())).mandatory(template.isMandatory()).status(ComplianceStatus.PENDING).build());
            audit.record(null,"COMPLIANCE_REQUIREMENT_INSTANTIATED","COMPLIANCE_REQUIREMENT",req.getId(),applicationId,null,"SUCCESS","schemeConfigVersion="+app.getSchemeConfigVersion()+"; template="+template.getId());created++;
        }return created;
    }

    @Transactional(readOnly = true)
    public ComplianceRequirementResponse getRequirement(UUID id) {
        return ComplianceRequirementResponse.from(findRequirement(id));
    }

    @Transactional(readOnly = true)
    public ComplianceRequirement findRequirement(UUID id) {
        return requirementRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("ComplianceRequirement", id));
    }

    @Transactional(readOnly = true)
    public List<ComplianceRequirementResponse> listByApplication(UUID applicationId) {
        return requirementRepository.findByApplicationId(applicationId).stream()
                .map(ComplianceRequirementResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<ComplianceRequirementResponse> listByStage(UUID stageId) {
        return requirementRepository.findByStageId(stageId).stream()
                .map(ComplianceRequirementResponse::from)
                .toList();
    }

    public ComplianceRequirementResponse submitCompliance(UUID id, SubmitComplianceRequest request,AccountPrincipal actor) {
        ComplianceRequirement req = findRequirement(id);
        if(actor==null||actor.role()!=SgdtsRole.BENEFICIARY||actor.beneficiaryId()==null||!actor.beneficiaryId().equals(req.getBeneficiaryId()))throw new AccessDeniedException("Only the owning beneficiary may submit this compliance evidence");

        if (!List.of(ComplianceStatus.PENDING, ComplianceStatus.REJECTED, ComplianceStatus.OVERDUE).contains(req.getStatus())) {
            throw new BusinessException("Cannot submit compliance in status: " + req.getStatus());
        }

        req.setStatus(ComplianceStatus.SUBMITTED);
        req.setSubmittedAt(LocalDateTime.now(clock));
        req.setSubmittedBy(actor.beneficiaryId().toString());
        if(request.getDocumentId()!=null){var doc=documents.findByIdAndApplicationId(request.getDocumentId(),req.getApplicationId()).orElseThrow(()->new AccessDeniedException("Evidence document is not attached to this application"));if(!doc.getBeneficiaryId().equals(req.getBeneficiaryId())||!doc.isCurrentVersion()||doc.getReviewStatus()==com.sgdts.sgdts.documents.DocumentReviewStatus.REJECTED||doc.getReviewStatus()==com.sgdts.sgdts.documents.DocumentReviewStatus.SUPERSEDED)throw new BusinessException("Attach the current, non-rejected document version for this beneficiary");String required=req.getRequiredDocumentTypes();if(required!=null&&!required.isBlank()&&java.util.Arrays.stream(required.split(",")).noneMatch(t->t.trim().equalsIgnoreCase(doc.getDocumentType())))throw new BusinessException("Uploaded document category does not satisfy this compliance requirement");}
        else if(req.getRequiredDocumentTypes()!=null&&!req.getRequiredDocumentTypes().isBlank())throw new BusinessException("Upload and attach the required compliance evidence document before submission");
        req.setEvidenceDocumentId(request.getDocumentId());
        if (request.getRemarks() != null) {
            req.setRemarks(request.getRemarks());
        }

        ComplianceRequirement saved = requirementRepository.save(req);
        audit.record(actor,"COMPLIANCE_SUBMITTED","COMPLIANCE_REQUIREMENT",saved.getId(),saved.getApplicationId(),request.getRemarks(),"SUCCESS","evidenceDocumentId="+request.getDocumentId());
        log.info("Submitted ComplianceRequirement id={} by {}", saved.getId(), actor.beneficiaryId());
        return ComplianceRequirementResponse.from(saved);
    }

    public ComplianceRequirementResponse startReview(UUID id, AccountPrincipal actor) {
        var requirement = findRequirement(id);
        requireAssignedReviewer(requirement, actor);
        if (requirement.getStatus() != ComplianceStatus.SUBMITTED) {
            throw new ConflictException("Only a submitted requirement can enter review");
        }
        requirement.setStatus(ComplianceStatus.UNDER_REVIEW);
        audit.record(actor, "COMPLIANCE_REVIEW_STARTED", "COMPLIANCE_REQUIREMENT", id,
                requirement.getApplicationId(), null, "SUCCESS", null);
        return ComplianceRequirementResponse.from(requirement);
    }

    private void requireAssignedReviewer(ComplianceRequirement requirement, AccountPrincipal actor) {
        if (actor == null || actor.officerId() == null
                || actor.role() == SgdtsRole.BENEFICIARY || actor.role() == SgdtsRole.ADMINISTRATOR
                || actor.role() == SgdtsRole.AUDITOR) {
            throw new AccessDeniedException("An assigned operational officer must review compliance");
        }
        applicationAccess.requireRead(requirement.getApplicationId(), actor);
    }

    public ComplianceRequirementResponse verifyCompliance(UUID id, VerifyComplianceRequest request,AccountPrincipal actor) {
        ComplianceRequirement req = findRequirement(id);
        requireAssignedReviewer(req, actor);
        if (req.getEvidenceDocumentId() != null) {
            var evidence = documents.findByIdAndApplicationId(req.getEvidenceDocumentId(), req.getApplicationId())
                    .orElseThrow(() -> new BusinessException("The submitted evidence is no longer available"));
            documentAccess.requireReview(req.getApplicationId(), evidence.getDocumentType(), actor);
            if (request.isApproved() && (!evidence.isCurrentVersion()
                    || evidence.getReviewStatus() != com.sgdts.sgdts.documents.DocumentReviewStatus.VERIFIED)) {
                throw new ConflictException("Verify the current document version before approving this requirement");
            }
        } else if (request.isApproved() && req.getRequiredDocumentTypes() != null && !req.getRequiredDocumentTypes().isBlank()) {
            throw new ConflictException("This requirement needs verified document evidence");
        }
        if(req.getStatus()!=ComplianceStatus.SUBMITTED&&req.getStatus()!=ComplianceStatus.UNDER_REVIEW&&(req.getStatus()!=ComplianceStatus.OVERDUE||req.getSubmittedAt()==null))throw new ConflictException("Only submitted or returned compliance can be reviewed");
        if(request.getRemarks()==null||request.getRemarks().isBlank())throw new BusinessException("A reason is required for the compliance decision");

        if (request.isApproved()) {
            req.setStatus(ComplianceStatus.VERIFIED);
        } else {
            req.setStatus(ComplianceStatus.REJECTED);
        }

        req.setVerifiedAt(LocalDateTime.now(clock));
        req.setVerifiedBy(actor.officerId());
        if (request.getRemarks() != null) {
            req.setRemarks(request.getRemarks());
        }

        ComplianceRequirement saved = requirementRepository.save(req);
        notifications.queueComplianceNotice(saved.getApplicationId(), saved.getBeneficiaryId(), saved.getStatus().name());
        if(request.isApproved()&&saved.isMandatory())nonComplianceService.resolveOpenFlagForRequirement(saved.getId(),request.getRemarks(),actor);
        audit.record(actor,request.isApproved()?"COMPLIANCE_VERIFIED":"COMPLIANCE_REJECTED","COMPLIANCE_REQUIREMENT",saved.getId(),saved.getApplicationId(),request.getRemarks(),"SUCCESS","status="+saved.getStatus());
        log.info("Verified ComplianceRequirement id={} decision={} by {}", saved.getId(), req.getStatus(), actor.officerId());
        return ComplianceRequirementResponse.from(saved);
    }

    public ComplianceRequirementResponse waiveCompliance(UUID id,String reason,AccountPrincipal actor){
        if(actor==null||actor.role()!=SgdtsRole.ADMINISTRATOR)throw new AccessDeniedException("Only an administrator may waive a mandatory requirement");
        if(reason==null||reason.isBlank())throw new BusinessException("A documented waiver reason is required");
        ComplianceRequirement req=findRequirement(id);if(!req.isMandatory())throw new BusinessException("Optional compliance does not require a waiver");
        if(req.getStatus()==ComplianceStatus.VERIFIED||req.getStatus()==ComplianceStatus.WAIVED)throw new ConflictException("Requirement is already satisfied");
        req.setStatus(ComplianceStatus.WAIVED);req.setVerifiedAt(LocalDateTime.now(clock));req.setVerifiedBy(actor.email());req.setRemarks(reason.trim());ComplianceRequirement saved=requirementRepository.save(req);
        nonComplianceService.resolveOpenFlagForRequirement(saved.getId(),reason,actor);
        audit.record(actor,"COMPLIANCE_WAIVED","COMPLIANCE_REQUIREMENT",saved.getId(),saved.getApplicationId(),reason,"SUCCESS","mandatory waiver authorized");return ComplianceRequirementResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<ComplianceRequirementResponse> listOverdue(AccountPrincipal actor) {
        var today = LocalDate.now(clock);
        if (actor == null) throw new AccessDeniedException("Authentication is required");
        if (actor.role() == SgdtsRole.ADMINISTRATOR) {
            return requirementRepository.findByDueDateLessThanAndStatusNotIn(today, SATISFIED_OR_TERMINAL_STATUSES)
                    .stream().map(ComplianceRequirementResponse::from).toList();
        }
        var ids = applicationAccess.assignedApplicationIds(actor);
        if (ids.isEmpty()) return List.of();
        return requirementRepository.findByApplicationIdInAndDueDateLessThanAndStatusNotIn(ids, today,
                SATISFIED_OR_TERMINAL_STATUSES).stream().map(ComplianceRequirementResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public boolean isStageComplianceMet(UUID stageId) {
        var compliance = stageCompliance(stageId);
        return !compliance.unavailable() && compliance.blockers().isEmpty();
    }

    @Transactional(readOnly = true)
    public List<StageComplianceBlocker> stageComplianceBlockers(UUID stageId) {
        return stageCompliance(stageId).blockers();
    }

    public record StageComplianceBlocker(UUID requirementId, UUID templateId, String title, String status) {}

    private record StageCompliance(boolean unavailable, List<StageComplianceBlocker> blockers) {}

    private StageCompliance stageCompliance(UUID stageId) {
        var stage = stageId == null ? null : stages.findById(stageId).orElse(null);
        var plan = stage == null ? null : plans.findById(stage.getPlanId()).orElse(null);
        if (plan == null) {
            return new StageCompliance(true, List.of());
        }

        GrantApplication app = applicationService.findApplication(plan.getApplicationId());
        var mandatoryRequirements = java.util.stream.Stream.concat(
                        requirementRepository.findByStageIdAndMandatoryTrue(stageId).stream(),
                        requirementRepository.findByApplicationIdAndStageNameIgnoreCase(app.getId(), stage.getStageName()).stream()
                                .filter(requirement -> requirement.getStageId() == null || stageId.equals(requirement.getStageId())))
                .filter(ComplianceRequirement::isMandatory)
                .filter(requirement -> app.getId().equals(requirement.getApplicationId()))
                .distinct()
                .toList();
        var presentTemplates = mandatoryRequirements.stream()
                .map(ComplianceRequirement::getTemplateId)
                .collect(java.util.stream.Collectors.toSet());

        var blockers = new java.util.ArrayList<StageComplianceBlocker>();
        for (ComplianceRequirement requirement : mandatoryRequirements) {
            if (!SATISFIED_OR_TERMINAL_STATUSES.contains(requirement.getStatus())) {
                blockers.add(new StageComplianceBlocker(requirement.getId(), requirement.getTemplateId(),
                        requirement.getTitle(), requirement.getStatus().name()));
            }
        }
        for (SchemeComplianceRequirement template : templates.findBySchemeIdAndSchemeConfigVersionAndStageNameIgnoreCase(
                app.getSchemeId(), app.getSchemeConfigVersion(), stage.getStageName())) {
            if (template.isActive() && template.isMandatory() && !presentTemplates.contains(template.getId())) {
                blockers.add(new StageComplianceBlocker(null, template.getId(), template.getTitle(), "MISSING"));
            }
        }
        return new StageCompliance(false, blockers);
    }

    public int checkAndProcessOverdue() {
        LocalDate today = LocalDate.now(clock);
        List<ComplianceRequirement> overdueList = requirementRepository.findByDueDateLessThanAndStatusNotIn(
                today, SATISFIED_OR_TERMINAL_STATUSES);

        int processed = 0;
        for (ComplianceRequirement req : overdueList) {
            if (req.getStatus() == ComplianceStatus.PENDING) {
                req.setStatus(ComplianceStatus.OVERDUE);
                requirementRepository.save(req);
            }
            long daysOverdue = ChronoUnit.DAYS.between(req.getDueDate(), today);

            if (req.isMandatory()) {
                nonComplianceService.createFlagForOverdue(req, Math.max(1, daysOverdue));
            }

            processed++;
        }

        if (processed > 0) {
            log.info("Processed {} overdue compliance requirement(s)", processed);
        }
        return processed;
    }
}
