package com.sgdts.sgdts.disbursement;

import com.sgdts.sgdts.application.*;
import com.sgdts.sgdts.beneficiary.BeneficiaryService;
import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.compliance.ComplianceService;
import com.sgdts.sgdts.utilization.FundUtilizationService;
import com.sgdts.sgdts.verification.SanctionOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.beans.factory.annotation.Value;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional
public class PaymentBatchService {
    private final PaymentBatchRepository batches;
    private final PaymentJobRepository jobs;
    private final DisbursementStageRepository stages;
    private final DisbursementPlanRepository plans;
    private final ApplicationService applications;
    private final BeneficiaryService beneficiaries;
    private final ComplianceService compliance;
    private final FundUtilizationService utilization;
    private final PaymentGateway gateway;
    private final PaymentAudit audit;
    private final SanctionOrderRepository orders;
    private final com.sgdts.sgdts.notification.BeneficiaryNotificationService beneficiaryNotices;
    @Value("${sgdts.payment.max-attempts:3}") private int maxAttempts;

    public PaymentBatchResponse create(List<UUID> stageIds) {
        if (stageIds == null || stageIds.isEmpty() || stageIds.stream().anyMatch(Objects::isNull))
            throw new BusinessException("Select at least one eligible READY stage");
        if (new HashSet<>(stageIds).size() != stageIds.size())
            throw new BusinessException("Duplicate stage ids are not allowed");
        lockPlans(stageIds);
        var newJobs = new ArrayList<PaymentJob>();
        BigDecimal total = BigDecimal.ZERO;
        for (var id : stageIds) {
            var stage = stage(id);
            if (jobs.existsByStageId(id) || stage.getStatus() == DisbursementStageStatus.DISBURSED) {
                audit.rejected("DUPLICATE_PAYMENT", "DISBURSEMENT_STAGE", id, "Stage already paid or reserved");
                throw new ConflictException("A payment already exists for this stage");
            }
            var app = eligible(stage);
            total = total.add(stage.getAmount());
            newJobs.add(PaymentJob.builder().stageId(id).applicationId(app.getId())
                    .beneficiaryId(app.getBeneficiaryId()).amount(stage.getAmount()).status(PaymentJobStatus.QUEUED).build());
        }
        var batch = batches.save(PaymentBatch.builder().batchReference("SIM-BATCH-" + UUID.randomUUID())
                .status(PaymentBatchStatus.DRAFT).createdBy(PaymentAudit.actorId()).transactionCount(newJobs.size())
                .totalAmount(total).successfulAmount(BigDecimal.ZERO).failedAmount(BigDecimal.ZERO).build());
        newJobs.forEach(job -> job.setBatchId(batch.getId()));
        jobs.saveAll(newJobs);
        audit.record("BATCH_CREATED", "PAYMENT_BATCH", batch.getId(), null, null);
        return response(batch, newJobs);
    }

    private GrantApplication eligible(DisbursementStage stage) {
        if (stage.getStatus() != DisbursementStageStatus.READY)
            throw new BusinessException("Only READY stages can be paid");
        var plan = plans.findById(stage.getPlanId()).orElseThrow();
        if (plan.getPlanStatus() != DisbursementStatus.ACTIVE)
            throw new BusinessException("Stage plan must be ACTIVE");
        var app = applications.findApplication(plan.getApplicationId());
        if (app.getStatus() != ApplicationStatus.APPROVED || !beneficiaries.existsById(app.getBeneficiaryId()))
            throw new BusinessException("An approved application with a registered beneficiary is required");
        var order = orders.findByApplicationId(app.getId());
        if (order.isEmpty() || order.get().getValidatedAt() == null
                || order.get().getSanctionedAmount().compareTo(plan.getTotalSanctionedAmount()) != 0)
            throw new BusinessException("The plan requires a matching finance-validated sanction");
        if (stage.getAmount().signum() <= 0 || !compliance.isStageComplianceMet(stage.getId()))
            throw new BusinessException("Check stage amount and mandatory compliance before payment");
        return app;
    }

    private void lockPlans(List<UUID> ids) {
        // Every stage mutation takes the same parent lock. Consistent ordering covers multi-plan batches.
        for (var id : stages.planIdsForStages(ids)) plans.lockById(id).orElseThrow();
    }

    private PaymentBatch locked(UUID id) {
        return batches.lockById(id).orElseThrow(() -> new NotFoundException("PaymentBatch", id));
    }

    private DisbursementStage stage(UUID id) {
        return stages.findById(id).orElseThrow(() -> new NotFoundException("DisbursementStage", id));
    }

    @Transactional(readOnly=true)
    public org.springframework.data.domain.Page<PaymentBatchResponse> list(com.sgdts.sgdts.security.AccountPrincipal actor,
            org.springframework.data.domain.Pageable page) {
        return batches.visible(actor.role()!=com.sgdts.sgdts.security.SgdtsRole.FINANCE_OFFICER, actor.officerId(), page)
                .map(b -> response(b, jobs.findByBatchIdOrderByCreatedAtAsc(b.getId())));
    }

    @Transactional(readOnly=true)
    public PaymentBatchResponse get(UUID id) {
        var batch = batches.findById(id).orElseThrow(() -> new NotFoundException("PaymentBatch", id));
        return response(batch, jobs.findByBatchIdOrderByCreatedAtAsc(id));
    }

    @Transactional(readOnly=true)
    public PaymentJobResponse getJob(UUID id) {
        return detail(jobs.findById(id).orElseThrow(() -> new NotFoundException("PaymentJob", id)));
    }

    private List<PaymentJob> checkedJobs(PaymentBatch batch) {
        var items = jobs.findByBatchIdOrderByCreatedAtAsc(batch.getId());
        var ids = items.stream().map(PaymentJob::getStageId).toList();
        var total = items.stream().map(PaymentJob::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (items.isEmpty() || new HashSet<>(ids).size() != items.size() || total.compareTo(batch.getTotalAmount()) != 0
                || batch.getTransactionCount() != null && items.size() != batch.getTransactionCount())
            throw new BusinessException("Batch count or amount does not reconcile with its payment jobs");
        lockPlans(ids);
        for (var job : items) {
            if (batch.getStatus() == PaymentBatchStatus.VALIDATED && batch.getProcessedAt() != null
                    && (job.getStatus() == PaymentJobStatus.SUCCESS || job.getStatus() == PaymentJobStatus.FAILED)) continue;
            if (job.getStatus() != PaymentJobStatus.QUEUED)
                throw new BusinessException("Only pending jobs can enter batch processing");
            checkJob(job);
        }
        return items;
    }

    private DisbursementStage checkJob(PaymentJob job) {
        var stage = stage(job.getStageId());
        var app = eligible(stage);
        if (!job.getApplicationId().equals(app.getId()) || !job.getBeneficiaryId().equals(app.getBeneficiaryId())
                || job.getAmount().compareTo(stage.getAmount()) != 0)
            throw new BusinessException("Payment job differs from its approved tranche");
        return stage;
    }

    public PaymentBatchResponse validate(UUID id) {
        var batch = locked(id);
        if (batch.getStatus() != PaymentBatchStatus.DRAFT)
            throw new BusinessException("Only a draft batch can be validated");
        var items = checkedJobs(batch);
        batch.setStatus(PaymentBatchStatus.VALIDATED);
        batch.setTransactionCount(items.size());
        audit.record("BATCH_VALIDATED", "PAYMENT_BATCH", id, null, null);
        return response(batch, items);
    }

    public PaymentBatchResponse process(UUID id) {
        var batch = locked(id);
        if (batch.getStatus() != PaymentBatchStatus.VALIDATED) {
            if (batch.getProcessedAt() != null)
                audit.rejected("DUPLICATE_PAYMENT", "PAYMENT_BATCH", id, "Batch already processed");
            throw new BusinessException("Validate the batch before processing. Retry failed jobs individually.");
        }
        var items = checkedJobs(batch);
        batch.setStatus(PaymentBatchStatus.PROCESSING);
        audit.record("BATCH_PROCESSING_STARTED", "PAYMENT_BATCH", id, null, null);
        for (var job : items) {
            if (job.getStatus() == PaymentJobStatus.QUEUED) execute(job, stage(job.getStageId()));
        }
        finish(batch, items);
        return response(batch, items);
    }

    public PaymentBatchResponse retry(UUID jobId) {
        var batchId = jobs.batchIdForJob(jobId).orElseThrow(() -> new NotFoundException("PaymentJob", jobId));
        var batch = locked(batchId);
        var items = jobs.findByBatchIdOrderByCreatedAtAsc(batchId);
        var job = items.stream().filter(item -> item.getId().equals(jobId)).findFirst().orElseThrow();
        if (job.getStatus() != PaymentJobStatus.FAILED) {
            audit.rejected("PAYMENT_RETRY", "PAYMENT_JOB", jobId, "Job is not failed");
            throw new BusinessException("Only failed payments can be retried");
        }
        if (job.getAttemptCount() >= maxAttempts) throw new BusinessException("Maximum retry attempts exceeded");
        lockPlans(List.of(job.getStageId()));
        var stage = stage(job.getStageId());
        // Earlier releases stored FAILED on both the job and stage.
        if (stage.getStatus() == DisbursementStageStatus.FAILED) stage.setStatus(DisbursementStageStatus.READY);
        checkJob(job);
        audit.record("PAYMENT_RETRY", "DISBURSEMENT_STAGE", stage.getId(), job.getApplicationId(), null);
        execute(job, stage);
        finish(batch, items);
        return response(batch, items);
    }

    private void execute(PaymentJob job, DisbursementStage stage) {
        job.setStatus(PaymentJobStatus.PROCESSING);
        job.setAttemptCount(job.getAttemptCount() + 1);
        var result = gateway.process(job.getId(), job.getAmount());
        job.setProcessedAt(LocalDateTime.now());
        job.setGatewayMessage(result.message());
        if (!result.success()) {
            job.setStatus(PaymentJobStatus.FAILED);
            beneficiaryNotices.queuePortalNotice(job.getApplicationId(), "INTERNAL_PAYMENT_FAILED",
                    "An internal payment attempt failed. Check your application tracker for updates.");
            audit.failure("PAYMENT_FAILED", "DISBURSEMENT_STAGE", stage.getId(), job.getApplicationId(), result.message());
            return;
        }
        job.setStatus(PaymentJobStatus.SUCCESS);
        job.setTransactionReference(result.reference());
        stage.setStatus(DisbursementStageStatus.DISBURSED);
        stage.setReleasedAt(job.getProcessedAt());
        utilization.recordStageDisbursement(job.getApplicationId(), stage.getId(), job.getAmount());
        beneficiaryNotices.queuePortalNotice(job.getApplicationId(), "INTERNAL_PAYMENT_SUCCESS",
                "A stage was successfully processed by the SGDTS internal payment simulator.");
        audit.record("PAYMENT_SUCCESS", "DISBURSEMENT_STAGE", stage.getId(), job.getApplicationId(), result.reference());
        var plan = plans.findById(stage.getPlanId()).orElseThrow();
        var remaining = stages.findByPlanIdOrderByStageNumberAsc(plan.getId()).stream()
                .anyMatch(s -> s.getStatus() != DisbursementStageStatus.CANCELLED && s.getStatus() != DisbursementStageStatus.DISBURSED);
        if (!remaining) {
            plan.setPlanStatus(DisbursementStatus.COMPLETED);
            plan.setCompletedAt(job.getProcessedAt());
            audit.record("PLAN_COMPLETED", "DISBURSEMENT_PLAN", plan.getId(), job.getApplicationId(), null);
        }
    }

    private void finish(PaymentBatch batch, List<PaymentJob> items) {
        int successes = 0, failures = 0;
        BigDecimal paid = BigDecimal.ZERO, failed = BigDecimal.ZERO;
        for (var job : items) {
            if (job.getStatus() == PaymentJobStatus.SUCCESS) {
                successes++;
                paid = paid.add(job.getAmount());
            } else if (job.getStatus() == PaymentJobStatus.FAILED) {
                failures++;
                failed = failed.add(job.getAmount());
            }
        }
        batch.setSuccessfulTransactions(successes);
        batch.setFailedTransactions(failures);
        batch.setSuccessfulAmount(paid);
        batch.setFailedAmount(failed);
        batch.setStatus(failures == 0 ? PaymentBatchStatus.COMPLETED :
                successes == 0 ? PaymentBatchStatus.FAILED : PaymentBatchStatus.PARTIALLY_FAILED);
        batch.setProcessedAt(LocalDateTime.now());
        if (failures > 0) audit.failure("BATCH_PROCESSED", "PAYMENT_BATCH", batch.getId(), null, batch.getStatus().name());
        else audit.record("BATCH_PROCESSED", "PAYMENT_BATCH", batch.getId(), null, batch.getStatus().name());
    }

    private PaymentBatchResponse response(PaymentBatch b, List<PaymentJob> items) {
        return new PaymentBatchResponse(b.getId(), b.getBatchReference(), b.getStatus(), b.getTotalAmount(), items.size(),
                items.stream().filter(j -> j.getStatus() == PaymentJobStatus.SUCCESS).count(),
                items.stream().filter(j -> j.getStatus() == PaymentJobStatus.FAILED).count(),
                b.getSuccessfulAmount(), b.getFailedAmount(), b.getCreatedAt(), b.getProcessedAt(),
                items.stream().map(this::detail).toList());
    }

    private PaymentJobResponse detail(PaymentJob j) {
        return new PaymentJobResponse(j.getId(), j.getStageId(), j.getApplicationId(), j.getBeneficiaryId(), j.getAmount(),
                j.getStatus(), j.getAttemptCount(), j.getTransactionReference(), j.getGatewayMessage(), j.getCreatedAt(), j.getProcessedAt());
    }
}
