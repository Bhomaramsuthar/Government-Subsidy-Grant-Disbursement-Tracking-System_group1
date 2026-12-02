package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.application.*;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.beneficiary.BeneficiaryRepository;
import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.disbursement.*;
import com.sgdts.sgdts.scheme.SchemeRepository;
import com.sgdts.sgdts.security.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

@Service @Transactional @RequiredArgsConstructor
public class HistoricalSanctionService {
    private final ApplicationRepository applications;
    private final VerificationWorkflowRepository workflows;
    private final VerificationTaskRepository tasks;
    private final VerificationService transitions;
    private final SanctionOrderRepository orders;
    private final DisbursementPlanRepository plans;
    private final SupplementarySanctionRepository supplements;
    private final BeneficiaryRepository beneficiaries;
    private final SchemeRepository schemes;
    private final OperationalAuditService audit;
    private final Clock clock;

    public record Case(UUID id, String reference, String beneficiary, boolean started, boolean hasPlan) {}
    @Transactional(readOnly=true)
    public Page<Case> list(int page, AccountPrincipal actor) {
        requireAdmin(actor);
        if(page<0) throw new BusinessException("Page must be non-negative");
        return applications.historicalSanctionCases(PageRequest.of(page,20,Sort.by("referenceNumber"))).map(app ->
                new Case(app.getId(),app.getReferenceNumber(),beneficiaries.findById(app.getBeneficiaryId()).orElseThrow().getFullName(),
                        tasks.existsByApplicationIdAndHistoricalOrderReviewTrue(app.getId()),plans.existsByApplicationId(app.getId())));
    }

    public UUID refer(UUID applicationId, String officer, String reason, AccountPrincipal admin) {
        requireAdmin(admin);
        var workflow=workflows.lockByApplicationId(applicationId).orElseThrow(() -> new ConflictException("The original verification workflow is missing"));
        var app=applications.findById(applicationId).orElseThrow();
        requireApprovedHistory(workflow,app);
        if (orders.existsByApplicationId(applicationId) || tasks.existsByApplicationIdAndHistoricalOrderReviewTrue(applicationId))
            throw new ConflictException("A sanction order or historical review already exists for this case");
        var task=newTask(workflow,VerificationStage.SENIOR_APPROVAL);
        transitions.reassignTask(task.getId(),officer,reason,admin);
        audit.record(admin,"HISTORICAL_ORDER_REFERRED","VERIFICATION_TASK",task.getId(),applicationId,reason,"ASSIGNED",null);
        return task.getId();
    }

    public SanctionController.OrderView record(UUID taskId, HistoricalSanctionController.Source source, AccountPrincipal actor) {
        var task=tasks.lockForDecision(taskId).orElseThrow(() -> new NotFoundException("Verification task",taskId));
        if(actor==null || actor.role()!=SgdtsRole.SANCTIONING_OFFICER || actor.officerId()==null
                || !actor.officerId().equalsIgnoreCase(task.getAssignedOfficerId()) || task.getStage()!=VerificationStage.SENIOR_APPROVAL
                || !task.isHistoricalOrderReview()) throw new AccessDeniedException("The assigned historical order reviewer is required");
        var workflow=workflows.findById(task.getWorkflowId()).orElseThrow();
        var app=applications.findById(task.getApplicationId()).orElseThrow();
        requireApprovedHistory(workflow,app);
        if(task.isTerminal() || orders.existsByApplicationId(app.getId())) throw new ConflictException("This order has already been recorded");
        if(source.date().isAfter(LocalDate.now(clock)) || (app.getSubmittedAt()!=null && source.date().isBefore(app.getSubmittedAt().toLocalDate())))
            throw new BusinessException("Use the original order date between submission and today");
        var amount=source.amount();
        if(amount.signum()<=0 || amount.stripTrailingZeros().scale()>2 || amount.compareTo(app.getRequestedAmount())>0)
            throw new BusinessException("The original amount must be positive, within the request and have at most two decimals");
        var existing=plans.findByApplicationId(app.getId());
        existing.ifPresent(plan -> {
            var supplementary=supplements.findByPlanId(plan.getId()).stream().map(SupplementarySanction::getAmount).reduce(BigDecimal.ZERO,BigDecimal::add);
            if(amount.compareTo(plan.getTotalSanctionedAmount().subtract(supplementary))!=0)
                throw new ConflictException("The source order amount does not match the original plan amount excluding supplementary sanctions");
        });
        String reference=source.reference().strip();
        if(orders.existsByOrderReferenceIgnoreCase(reference)) throw new ConflictException("That order reference is already recorded");
        var now=LocalDateTime.now(clock);
        var order=orders.saveAndFlush(SanctionOrder.builder().applicationId(app.getId()).taskId(taskId).orderReference(reference)
                .applicationReference(app.getReferenceNumber()).beneficiaryName(beneficiaries.findById(app.getBeneficiaryId()).orElseThrow().getFullName())
                .schemeName(schemes.findById(app.getSchemeId()).orElseThrow().getName()).decision("APPROVE").resultingStatus("APPROVED")
                .sanctionedAmount(amount).sanctionedBy(source.authority().strip()).sanctionedAt(source.date().atStartOfDay())
                .recordedAt(now).recordedBy(actor.officerId()).existingPlan(existing.isPresent()).remarks(source.remarks().strip()).build());
        task.setStatus(TaskStatus.COMPLETED);
        task.setDecision(Decision.APPROVE);
        task.setCompletedAt(now);
        task.setComments("Original sanction order recorded: "+reference);
        newTask(workflow,VerificationStage.FINANCE_REVIEW);
        audit.record(actor,"HISTORICAL_ORDER_RECORDED","SANCTION_ORDER",order.getId(),app.getId(),source.remarks(),"AWAITING_FINANCIAL_VALIDATION",null);
        return SanctionController.OrderView.from(order);
    }

    private VerificationTask newTask(VerificationWorkflow wf, VerificationStage stage) {
        return tasks.saveAndFlush(VerificationTask.builder().workflowId(wf.getId()).applicationId(wf.getApplicationId())
                .stage(stage).historicalOrderReview(true).dueAt(LocalDateTime.now(clock).plusHours(72)).build());
    }
    static void requireApprovedHistory(VerificationWorkflow wf, GrantApplication app) {
        if(app.getStatus()!=ApplicationStatus.APPROVED || wf.getStatus()!=TaskStatus.COMPLETED || wf.getFinalDecision()!=Decision.APPROVE)
            throw new ConflictException("Historical reconciliation requires an approved application and a completed approval workflow");
    }
    private static void requireAdmin(AccountPrincipal actor) {
        if(actor==null || actor.role()!=SgdtsRole.ADMINISTRATOR) throw new AccessDeniedException("Only administrators refer historical orders");
    }
}
