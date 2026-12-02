package com.sgdts.sgdts.disbursement;

import com.sgdts.sgdts.application.ApplicationService;
import com.sgdts.sgdts.application.ApplicationStatus;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.ConflictException;
import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.compliance.ComplianceService;
import com.sgdts.sgdts.disbursement.dto.*;
import com.sgdts.sgdts.utilization.FundUtilizationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class DisbursementService {

    private final DisbursementPlanRepository planRepository;
    private final DisbursementStageRepository stageRepository;
    private final ApplicationService applicationService;
    private final ComplianceService complianceService;
    private final PaymentBatchService payments;
    private final PaymentAudit audit;
    private final com.sgdts.sgdts.verification.SanctionOrderRepository sanctionOrders;


    private static final List<DisbursementStatus> BLOCKING_PLAN_STATUSES = List.of(
            DisbursementStatus.DRAFT,
            DisbursementStatus.ACTIVE
    );

    public DisbursementPlanResponse createPlan(CreateDisbursementPlanRequest request) {
        GrantApplication application = applicationService.findApplication(request.getApplicationId());

        // 1. Only APPROVED applications can create a disbursement plan
        if (application.getStatus() != ApplicationStatus.APPROVED) {
            throw new BusinessException("Cannot create disbursement plan for application with status: "
                    + application.getStatus() + ". Only APPROVED applications are eligible.");
        }

        // 2. Only one ACTIVE/DRAFT plan per application
        if (planRepository.existsByApplicationIdAndPlanStatusIn(request.getApplicationId(), BLOCKING_PLAN_STATUSES)) {
            throw new ConflictException("An active or draft disbursement plan already exists for this application");
        }

        var sanction = sanctionOrders.lockForPlan(application.getId())
                .filter(order -> order.getValidatedAt() != null)
                .orElseThrow(() -> new BusinessException("A financially validated sanction order is required to create a plan"));
        if (planRepository.existsByApplicationId(application.getId()))
            throw new ConflictException("A plan already exists for this sanction order");
        DisbursementPlan plan = DisbursementPlan.builder()
                .applicationId(request.getApplicationId())
                .totalSanctionedAmount(sanction.getSanctionedAmount())
                .planStatus(DisbursementStatus.DRAFT)
                .notes(request.getNotes())
                .createdBy(PaymentAudit.actorId())
                .build();

        DisbursementPlan saved = planRepository.save(plan);
        audit.record("PLAN_CREATED", "DISBURSEMENT_PLAN", saved.getId(), application.getId(), null);
        log.info("Created disbursement plan id={} for application={}", saved.getId(), saved.getApplicationId());
        return DisbursementPlanResponse.from(saved, List.of());
    }

    @Transactional(readOnly = true)
    public DisbursementPlanResponse getPlan(UUID id) {
        DisbursementPlan plan = findPlan(id);
        List<DisbursementStage> stages = stageRepository.findByPlanIdOrderByStageNumberAsc(plan.getId());
        return DisbursementPlanResponse.from(plan, stages);
    }

    @Transactional(readOnly = true)
    public DisbursementPlanResponse getPlanByApplication(UUID applicationId) {
        DisbursementPlan plan = planRepository.findByApplicationId(applicationId)
                .orElseThrow(() -> new NotFoundException("DisbursementPlan for application", applicationId));
        List<DisbursementStage> stages = stageRepository.findByPlanIdOrderByStageNumberAsc(plan.getId());
        return DisbursementPlanResponse.from(plan, stages);
    }

    public DisbursementPlanResponse createNextDisbursement(UUID planId, SupplementarySanctionRequest request) {
        DisbursementPlan plan = findPlan(planId);
        if (plan.getPlanStatus() != DisbursementStatus.COMPLETED) {
            throw new BusinessException("A supplementary disbursement can only follow a completed plan");
        }
        throw new BusinessException("An additional sanction requires a separately issued order. Finance cannot increase the sanctioned amount.");
    }

    private DisbursementPlan lockPlan(UUID id) {
        return planRepository.lockById(id).orElseThrow(() -> new NotFoundException("DisbursementPlan", id));
    }

    private DisbursementPlan lockStagePlan(UUID stageId) {
        var ids = stageRepository.planIdsForStages(List.of(stageId));
        if (ids.isEmpty()) throw new NotFoundException("DisbursementStage", stageId);
        return lockPlan(ids.getFirst());
    }

    private void requireDraft(DisbursementPlan plan) {
        if (plan.getPlanStatus() != DisbursementStatus.DRAFT)
            throw new BusinessException("Change allocations while the plan is DRAFT");
    }

    private void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0 || amount.scale() > 2 || amount.precision() - amount.scale() > 17)
            throw new BusinessException("Stage amount must be positive and fit a two-decimal currency amount");
    }

    @Transactional(readOnly = true)
    public DisbursementPlan findPlan(UUID id) {
        return planRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("DisbursementPlan", id));
    }

    public DisbursementPlanResponse updatePlan(UUID id, UpdateDisbursementPlanRequest request) {
        DisbursementPlan plan = lockPlan(id);
        if (request.getNotes() != null) {
            plan.setNotes(request.getNotes());
        }
        plan.setUpdatedBy(PaymentAudit.actorId());
        DisbursementPlan saved = planRepository.save(plan);
        List<DisbursementStage> stages = stageRepository.findByPlanIdOrderByStageNumberAsc(plan.getId());
        return DisbursementPlanResponse.from(saved, stages);
    }

    public DisbursementPlanResponse activatePlan(UUID id) {
        DisbursementPlan plan = lockPlan(id);

        if (plan.getPlanStatus() != DisbursementStatus.DRAFT && plan.getPlanStatus() != DisbursementStatus.ON_HOLD) {
            throw new BusinessException("Cannot activate plan with status: " + plan.getPlanStatus());
        }

        List<DisbursementStage> stages = stageRepository.findByPlanIdOrderByStageNumberAsc(plan.getId());
        if (stages.isEmpty()) {
            throw new BusinessException("Cannot activate plan without any stages");
        }

        // Validate total stage amounts equal totalSanctionedAmount
        BigDecimal totalStageAmount = stageRepository.sumAmountByPlanIdAndStatusNot(plan.getId(), DisbursementStageStatus.CANCELLED);
        if (totalStageAmount.compareTo(plan.getTotalSanctionedAmount()) != 0) {
            throw new BusinessException("Total stage amounts (" + totalStageAmount
                    + ") must equal total sanctioned amount (" + plan.getTotalSanctionedAmount() + ")");
        }

        var application = applicationService.findApplication(plan.getApplicationId());
        var order = sanctionOrders.findByApplicationId(application.getId());
        if (application.getStatus() != ApplicationStatus.APPROVED || order.isEmpty() || order.get().getValidatedAt() == null
                || order.get().getSanctionedAmount().compareTo(plan.getTotalSanctionedAmount()) != 0)
            throw new BusinessException("Activation requires an approved application and matching financially validated order");

        var numbers = new java.util.HashSet<Integer>();
        for (var stage : stages) {
            if (stage.getStatus() == DisbursementStageStatus.CANCELLED) continue;
            if (stage.getStatus() == DisbursementStageStatus.ON_HOLD) throw new BusinessException("Resolve held stages before activation");
            validateAmount(stage.getAmount());
            if (stage.getStageNumber() < 1 || !numbers.add(stage.getStageNumber()) || stage.getScheduledDate() == null)
                throw new BusinessException("Every tranche requires a unique positive stage number and scheduled date");
        }
        plan.setPlanStatus(DisbursementStatus.ACTIVE);
        plan.setActivatedAt(LocalDateTime.now());
        audit.record("PLAN_ACTIVATED", "DISBURSEMENT_PLAN", id, plan.getApplicationId(), null);
        DisbursementPlan saved = planRepository.save(plan);
        log.info("Activated disbursement plan id={}", saved.getId());
        return DisbursementPlanResponse.from(saved, stages);
    }

    public DisbursementPlanResponse holdPlan(UUID id) {
        DisbursementPlan plan = lockPlan(id);
        if (plan.getPlanStatus() != DisbursementStatus.ACTIVE) {
            throw new BusinessException("Only ACTIVE plans can be put ON_HOLD. Current status: " + plan.getPlanStatus());
        }
        plan.setPlanStatus(DisbursementStatus.ON_HOLD);
        DisbursementPlan saved = planRepository.save(plan);
        log.info("Put disbursement plan id={} ON_HOLD", saved.getId());
        List<DisbursementStage> stages = stageRepository.findByPlanIdOrderByStageNumberAsc(plan.getId());
        return DisbursementPlanResponse.from(saved, stages);
    }

    public DisbursementPlanResponse cancelPlan(UUID id) {
        DisbursementPlan plan = lockPlan(id);
        if (plan.getPlanStatus() != DisbursementStatus.DRAFT && plan.getPlanStatus() != DisbursementStatus.ACTIVE) {
            throw new BusinessException("Cannot cancel plan in status: " + plan.getPlanStatus());
        }
        plan.setPlanStatus(DisbursementStatus.CANCELLED);
        DisbursementPlan saved = planRepository.save(plan);
        log.info("Cancelled disbursement plan id={}", saved.getId());
        List<DisbursementStage> stages = stageRepository.findByPlanIdOrderByStageNumberAsc(plan.getId());
        return DisbursementPlanResponse.from(saved, stages);
    }

    // ================= STAGE OPERATIONS =================

    public DisbursementStageResponse addStage(UUID planId, CreateDisbursementStageRequest request) {
        DisbursementPlan plan = lockPlan(planId);
        requireDraft(plan);
        validateAmount(request.getAmount());


        if (stageRepository.existsByPlanIdAndStageNumber(planId, request.getStageNumber())) {
            throw new ConflictException("Stage number " + request.getStageNumber() + " already exists in this plan");
        }

        BigDecimal currentSum = stageRepository.sumAmountByPlanIdAndStatusNot(planId, DisbursementStageStatus.CANCELLED);
        BigDecimal newTotal = currentSum.add(request.getAmount());
        if (newTotal.compareTo(plan.getTotalSanctionedAmount()) > 0) {
            throw new BusinessException("Adding this stage with amount " + request.getAmount()
                    + " would make total stage amount (" + newTotal
                    + ") exceed the sanctioned amount (" + plan.getTotalSanctionedAmount() + ")");
        }

        DisbursementStage stage = DisbursementStage.builder()
                .planId(planId)
                .stageNumber(request.getStageNumber())
                .stageName(request.getStageName())
                .amount(request.getAmount())
                .scheduledDate(request.getScheduledDate())
                .releaseCondition(request.getReleaseCondition())
                .status(DisbursementStageStatus.SCHEDULED)
                .notes(request.getNotes())
                .build();

        DisbursementStage saved = stageRepository.save(stage);
        audit.record("STAGE_CREATED", "DISBURSEMENT_STAGE", saved.getId(), plan.getApplicationId(), saved.getStageName());
        log.info("Added stage {} to plan id={}", saved.getStageNumber(), planId);
        return DisbursementStageResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<DisbursementStageResponse> getStages(UUID planId) {
        findPlan(planId);
        return stageRepository.findByPlanIdOrderByStageNumberAsc(planId).stream()
                .map(DisbursementStageResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DisbursementStageResponse getStage(UUID stageId) {
        return DisbursementStageResponse.from(findStage(stageId));
    }

    @Transactional(readOnly = true)
    public DisbursementStage findStage(UUID stageId) {
        return stageRepository.findById(stageId)
                .orElseThrow(() -> new NotFoundException("DisbursementStage", stageId));
    }

    public DisbursementStageResponse updateStage(UUID stageId, UpdateDisbursementStageRequest request) {
        var plan = lockStagePlan(stageId);
        DisbursementStage stage = findStage(stageId);
        if (stage.getStatus() != DisbursementStageStatus.SCHEDULED)
            throw new BusinessException("Only scheduled stages can be edited");
        if (plan.getPlanStatus() != DisbursementStatus.DRAFT && plan.getPlanStatus() != DisbursementStatus.ACTIVE)
            throw new BusinessException("The plan is closed or on hold");
        if (request.getStageName() != null && request.getStageName().isBlank())
            throw new BusinessException("A stage name is required");
        if (request.getAmount() != null && request.getAmount().compareTo(stage.getAmount()) != 0) {
            requireDraft(plan);
            validateAmount(request.getAmount());
            BigDecimal currentSumWithoutThis = stageRepository.sumAmountByPlanIdAndStatusNot(stage.getPlanId(), DisbursementStageStatus.CANCELLED)
                    .subtract(stage.getAmount());
            BigDecimal newTotal = currentSumWithoutThis.add(request.getAmount());
            if (newTotal.compareTo(plan.getTotalSanctionedAmount()) > 0) {
                throw new BusinessException("Updated stage amount would make total stage amounts (" + newTotal
                        + ") exceed sanctioned amount (" + plan.getTotalSanctionedAmount() + ")");
            }
            stage.setAmount(request.getAmount());
        }

        if (request.getStageName() != null) {
            if (!request.getStageName().equals(stage.getStageName())) requireDraft(plan);
            stage.setStageName(request.getStageName());
        }
        if (request.getScheduledDate() != null) {
            stage.setScheduledDate(request.getScheduledDate());
        }
        if (request.getReleaseCondition() != null) {
            stage.setReleaseCondition(request.getReleaseCondition());
        }
        if (request.getNotes() != null) {
            stage.setNotes(request.getNotes());
        }

        DisbursementStage saved = stageRepository.save(stage);
        audit.record("STAGE_UPDATED", "DISBURSEMENT_STAGE", stageId, plan.getApplicationId(), saved.getStageName());
        log.info("Updated stage id={}", stageId);
        return DisbursementStageResponse.from(saved);
    }

    public DisbursementStageResponse prepareStage(UUID stageId) {
        var plan = lockStagePlan(stageId);
        if (plan.getPlanStatus() != DisbursementStatus.ACTIVE)
            throw new BusinessException("Activate the plan before preparing a stage");
        DisbursementStage stage = findStage(stageId);

        if (stage.getStatus() != DisbursementStageStatus.SCHEDULED) {
            throw new BusinessException("Stage can only be prepared from SCHEDULED status. Current: " + stage.getStatus());
        }

        // Mandatory compliance must be VERIFIED before stage can go READY
        if (!complianceService.isStageComplianceMet(stage.getId())) {
            audit.rejected("STAGE_READY", "DISBURSEMENT_STAGE", stageId, "Mandatory compliance incomplete");
            var blockers = complianceService.stageComplianceBlockers(stageId).stream()
                    .map(item -> {
                        UUID reference = item.requirementId() == null ? item.templateId() : item.requirementId();
                        return item.title() + " [" + reference + ", " + item.status() + "]";
                    })
                    .collect(java.util.stream.Collectors.joining(", "));
            String message = "Cannot prepare stage: mandatory compliance requirements are not verified or waived";
            throw new BusinessException(blockers.isEmpty() ? message : message + ". Outstanding requirements: " + blockers);
        }

        stage.setStatus(DisbursementStageStatus.READY);
        DisbursementStage saved = stageRepository.save(stage);
        audit.record("STAGE_READY", "DISBURSEMENT_STAGE", stageId, plan.getApplicationId(), null);
        log.info("Prepared stage id={} -> READY", stageId);
        return DisbursementStageResponse.from(saved);
    }

    public DisbursementStageResponse releaseStage(UUID stageId) {
        var batch = payments.create(List.of(stageId));
        payments.validate(batch.id());
        payments.process(batch.id());
        return getStage(stageId);
    }

    public DisbursementStageResponse holdStage(UUID stageId) {
        requireDraft(lockStagePlan(stageId));
        DisbursementStage stage = findStage(stageId);
        if (stage.getStatus() == DisbursementStageStatus.DISBURSED || stage.getStatus() == DisbursementStageStatus.CANCELLED) {
            throw new BusinessException("Cannot hold stage in status: " + stage.getStatus());
        }
        stage.setStatus(DisbursementStageStatus.ON_HOLD);
        DisbursementStage saved = stageRepository.save(stage);
        log.info("Stage id={} set to ON_HOLD", stageId);
        return DisbursementStageResponse.from(saved);
    }

    public DisbursementStageResponse cancelStage(UUID stageId) {
        var plan = lockStagePlan(stageId);
        requireDraft(plan);
        DisbursementStage stage = findStage(stageId);
        if (stage.getStatus() != DisbursementStageStatus.SCHEDULED && stage.getStatus() != DisbursementStageStatus.ON_HOLD) {
            throw new BusinessException("Only a scheduled or held draft stage can be cancelled");
        }
        stage.setStatus(DisbursementStageStatus.CANCELLED);
        DisbursementStage saved = stageRepository.save(stage);
        audit.record("STAGE_CANCELLED", "DISBURSEMENT_STAGE", stageId, plan.getApplicationId(), null);
        log.info("Cancelled stage id={}", stageId);
        return DisbursementStageResponse.from(saved);
    }
}
