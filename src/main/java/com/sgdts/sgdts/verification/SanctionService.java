package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.application.*;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.beneficiary.BeneficiaryRepository;
import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.eligibility.*;
import com.sgdts.sgdts.notification.*;
import com.sgdts.sgdts.scheme.*;
import com.sgdts.sgdts.security.*;
import com.sgdts.sgdts.verification.SanctionController.*;
import com.sgdts.sgdts.verification.dto.RecordDecisionRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional
public class SanctionService {
    private final VerificationTaskRepository tasks;
    private final VerificationWorkflowRepository workflows;
    private final VerificationService transitions;
    private final ApplicationService applications;
    private final EligibilityAssessmentRepository assessments;
    private final VerificationReportRepository reports;
    private final DistrictReviewRepository districtReviews;
    private final SchemeRepository schemes;
    private final BeneficiaryRepository beneficiaries;
    private final SanctionOrderRepository orders;
    private final OperationalAuditService audit;
    private final BeneficiaryClarificationService clarifications;
    private final Clock clock;

    public OrderView review(UUID id, AccountPrincipal actor) {
        var task = tasks.findById(id).orElseThrow(() -> new NotFoundException("Verification task",id));
        boolean finance = actor != null && actor.role() == SgdtsRole.FINANCE_OFFICER;
        requireAssignment(task, actor, finance);
        var order = orders.findByApplicationId(task.getApplicationId());
        if (finance && order.isEmpty()) throw new AccessDeniedException("Finance requires an approved sanction order");
        audit.record(actor,finance ? "FINANCE_REVIEW" : "SANCTION_REVIEW","VERIFICATION_TASK",id,
                task.getApplicationId(),null,"SUCCESS",null);
        return order.map(OrderView::from).orElse(null);
    }

    public String decide(UUID id, Determination input, AccountPrincipal actor) {
        var task = lockedTask(id,actor,false);
        var workflow = activeWorkflow(task);
        var app = applications.findApplication(task.getApplicationId());
        if (app.getStatus() != ApplicationStatus.UNDER_VERIFICATION || orders.existsByApplicationId(app.getId()))
            throw new ConflictException("This application is no longer awaiting sanction");
        if (input == null || input.decision() == null || input.reason() == null || input.reason().trim().length() < 8)
            throw new BusinessException("A decision and a reason of at least eight characters are required");
        if (input.decision() != Action.APPROVE && input.amount() != null)
            throw new BusinessException("An amount applies only to an approval");
        String reason = input.reason().trim();
        String result;
        UUID resource = task.getId();
        switch (input.decision()) {
            case APPROVE -> {
                checkVerification(workflow, app);
                var scheme = schemes.findById(app.getSchemeId()).orElseThrow();
                checkAmount(input.amount(), app, scheme);
                var beneficiary = beneficiaries.findById(app.getBeneficiaryId()).orElseThrow();
                var order = orders.saveAndFlush(SanctionOrder.builder()
                        .applicationId(app.getId()).taskId(id).orderReference("SO-" + UUID.randomUUID())
                        .applicationReference(app.getReferenceNumber()).beneficiaryName(beneficiary.getFullName())
                        .schemeName(scheme.getName()).sanctionedAmount(input.amount()).sanctionedBy(actor.officerId())
                        .sanctionedAt(LocalDateTime.now(clock)).remarks(reason).decision("APPROVE").resultingStatus("APPROVED")
                        .build());
                apply(task, actor, Decision.APPROVE, reason);
                resource = order.getId();
                result = "AWAITING_FINANCIAL_VALIDATION";
            }
            case REJECT -> {
                apply(task, actor, Decision.REJECT, reason);
                result = "REJECTED";
            }
            case ESCALATE -> {
                apply(task, actor, Decision.FLAG_FOR_REVIEW, reason);
                result = "ESCALATED";
            }
            default -> {
                reopenVerification(task, workflow, input, reason);
                result = "FIELD_VERIFICATION";
            }
        }
        audit.record(actor, "SANCTION_" + input.decision(),input.decision()==Action.APPROVE?"SANCTION_ORDER":"VERIFICATION_TASK",
                resource, app.getId(), reason, result, null);
        return result;
    }

    public OrderView validate(UUID id, AccountPrincipal actor) {
        var task = lockedTask(id,actor,true);
        var workflow = task.isHistoricalOrderReview() ? workflows.findById(task.getWorkflowId()).orElseThrow() : activeWorkflow(task);
        var app = applications.findApplication(task.getApplicationId());
        var order = orders.findByApplicationId(app.getId()).orElseThrow(() -> new ConflictException("The sanction order is missing"));
        if (app.getStatus()!=ApplicationStatus.APPROVED || !order.getDecision().equals("APPROVE"))
            throw new ConflictException("An approved application and sanction order are required");
        if (actor.officerId().equalsIgnoreCase(order.getSanctionedBy()) || actor.officerId().equalsIgnoreCase(order.getRecordedBy()))
            throw new AccessDeniedException("Sanction and financial validation require different officers");
        var approval = tasks.findById(order.getTaskId()).orElseThrow();
        if (!approval.getWorkflowId().equals(workflow.getId()) || approval.getDecision()!=Decision.APPROVE
                || approval.getStatus()!=TaskStatus.COMPLETED || approval.getStage()!=VerificationStage.SENIOR_APPROVAL)
            throw new ConflictException("The corresponding sanction task is incomplete");
        if (task.isHistoricalOrderReview()) {
            HistoricalSanctionService.requireApprovedHistory(workflow, app);
            if (!approval.isHistoricalOrderReview() || order.getRecordedAt()==null) throw new ConflictException("Historical order record is incomplete");
        } else {
            checkVerification(workflow,app);
            checkAmount(order.getSanctionedAmount(),app,schemes.findById(app.getSchemeId()).orElseThrow());
        }
        var now = LocalDateTime.now(clock);
        order.validate(actor.officerId(),now);
        task.setStatus(TaskStatus.COMPLETED);
        task.setComments("Financial validation complete: " + order.getOrderReference());
        task.setCompletedAt(now);
        if (!task.isHistoricalOrderReview()) {
            workflow.setStatus(TaskStatus.COMPLETED);
            workflow.setCompletedAt(now);
            workflow.setFinalDecision(Decision.APPROVE);
            app.setCurrentVerificationStage(null);
        }
        audit.record(actor,"FINANCIAL_VALIDATION","SANCTION_ORDER",order.getId(),app.getId(),
                "Checked approved order and verification prerequisites",OrderView.from(order).financeStatus(),null);
        return OrderView.from(order);
    }

    private void checkVerification(VerificationWorkflow wf, GrantApplication app) {
        if (assessments.findByApplicationId(app.getId()).filter(a -> a.getOutcome()==EligibilityOutcome.ELIGIBLE).isEmpty())
            throw new ConflictException("The application needs an eligible assessment");
        var latest = new EnumMap<VerificationStage,VerificationTask>(VerificationStage.class);
        tasks.findByWorkflowIdOrderByCreatedAtAsc(wf.getId()).forEach(t -> latest.put(t.getStage(),t));
        var required = VerificationService.sanctionRoute(wf.getStages());
        for (String name : required.subList(0, required.indexOf("SENIOR_APPROVAL"))) {
            var stage=VerificationStage.valueOf(name);
            var previous=latest.get(stage);
            if (previous==null || previous.getStatus()!=TaskStatus.COMPLETED || previous.getDecision()!=Decision.APPROVE)
                throw new ConflictException("Outstanding verification stage: "+name);
            if (stage==VerificationStage.FIELD_VERIFICATION && reports.findFirstByTaskIdOrderByReportVersionDesc(previous.getId())
                    .filter(r -> r.getOutcome()==VerificationReportOutcome.VERIFIED).isEmpty())
                throw new ConflictException("A verified field report is required");
            if (stage==VerificationStage.DISTRICT_REVIEW && districtReviews.findByApplicationIdOrderByRecordedAtDesc(app.getId()).stream()
                    .filter(r -> previous.getId().equals(r.getTaskId())).findFirst()
                    .filter(r -> r.getAction()==DistrictAction.RECOMMEND_APPROVAL).isEmpty())
                throw new ConflictException("A district approval recommendation is required");
        }
    }

    static void checkAmount(BigDecimal amount, GrantApplication app, Scheme scheme) {
        if (amount==null || amount.signum()<=0 || amount.stripTrailingZeros().scale()>2
                || amount.compareTo(app.getRequestedAmount())>0 || amount.compareTo(scheme.getMaxGrantAmount())>0
                || amount.compareTo(scheme.getMinGrantAmount())<0)
            throw new BusinessException("Use a positive amount in rupees and paise within the scheme limits and the original request");
    }
    private VerificationTask lockedTask(UUID id, AccountPrincipal actor, boolean finance) {
        var task=tasks.lockForDecision(id).orElseThrow(() -> new NotFoundException("Verification task",id));
        requireAssignment(task,actor,finance);
        if(task.isTerminal()) throw new ConflictException("This task is already closed");
        return task;
    }
    private static void requireAssignment(VerificationTask task, AccountPrincipal actor, boolean finance) {
        if (actor==null || actor.role()!=(finance?SgdtsRole.FINANCE_OFFICER:SgdtsRole.SANCTIONING_OFFICER)
                || task.getStage()!=(finance?VerificationStage.FINANCE_REVIEW:VerificationStage.SENIOR_APPROVAL)
                || actor.officerId()==null || !actor.officerId().equalsIgnoreCase(task.getAssignedOfficerId()))
            throw new AccessDeniedException("This action requires the assigned officer for this stage");
    }
    private VerificationWorkflow activeWorkflow(VerificationTask task) {
        var wf=workflows.findById(task.getWorkflowId()).orElseThrow();
        if (wf.getStatus()==TaskStatus.COMPLETED || !task.getStage().name().equals(wf.currentStageName()))
            throw new ConflictException("This task is outside the current workflow stage");
        return wf;
    }
    private void apply(VerificationTask task, AccountPrincipal actor, Decision decision, String reason) {
        var request = new RecordDecisionRequest();
        request.setActorId(actor.officerId());
        request.setDecision(decision);
        request.setComments(reason);
        transitions.applyDecision(task,request);
    }
    private void reopenVerification(VerificationTask task, VerificationWorkflow wf, Determination input, String reason) {
        Action action = input.decision();
        var route=new ArrayList<>(VerificationService.sanctionRoute(wf.getStages()));
        // A field report is routed to district review before it returns to sanction.
        route.remove("FIELD_VERIFICATION");
        route.remove("DISTRICT_REVIEW");
        int fieldIndex=route.indexOf("SENIOR_APPROVAL");
        route.addAll(fieldIndex,List.of("FIELD_VERIFICATION","DISTRICT_REVIEW"));
        wf.setStages(route);
        wf.setCurrentStageIndex(fieldIndex);
        task.setStatus(TaskStatus.COMPLETED);
        task.setDecision(Decision.RETURN_FOR_CORRECTION);
        task.setCompletedAt(LocalDateTime.now(clock));
        task.setComments(action + ": " + reason);
        var followup = transitions.createTask(wf,"FIELD_VERIFICATION");
        followup.setComments(task.getComments());
        applications.updateVerificationState(task.getApplicationId(),"FIELD_VERIFICATION",ApplicationStatus.UNDER_VERIFICATION);
        String instructions = input.beneficiaryInstructions();
        if (action != Action.REQUEST_ADDITIONAL_VERIFICATION || (instructions != null && !instructions.isBlank())) {
            String fallback = action == Action.REQUEST_ADDITIONAL_DOCUMENTS
                    ? "Upload additional supporting evidence for this application and explain what it shows."
                    : "Provide clarification about the details submitted with your application.";
            clarifications.issue(task, followup, action.name(),
                    instructions == null || instructions.isBlank() ? fallback : instructions.trim());
        }
    }
}
