package com.sgdts.sgdts.utilization;

import com.sgdts.sgdts.application.ApplicationService;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.utilization.dto.FundUtilizationResponse;
import com.sgdts.sgdts.utilization.dto.RecordUtilizationRequest;
import com.sgdts.sgdts.utilization.dto.UtilizationSummaryResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class FundUtilizationService {

    private final FundUtilizationRepository fundUtilizationRepository;
    private final ApplicationService applicationService;

    private final com.sgdts.sgdts.security.ApplicationAccessService access;
    private final com.sgdts.sgdts.documents.ApplicationDocumentRepository documents;
    private final com.sgdts.sgdts.audit.OperationalAuditService audit;


    @Transactional(readOnly = true)
    public org.springframework.data.domain.Page<FundUtilizationResponse> list(
            com.sgdts.sgdts.security.AccountPrincipal actor, UUID applicationId,
            UtilizationVerificationStatus status, org.springframework.data.domain.Pageable page) {
        if (actor == null) {
            throw new org.springframework.security.access.AccessDeniedException("Authentication is required");
        }
        org.springframework.data.jpa.domain.Specification<FundUtilization> scope = switch (actor.role()) {
            case FINANCE_OFFICER -> {
                if (actor.officerId() == null) {
                    throw new org.springframework.security.access.AccessDeniedException("Officer identity is required");
                }
                var ids = access.assignedApplicationIds(actor);
                if (ids.isEmpty()) yield (root, query, cb) -> cb.disjunction();
                yield (root, query, cb) -> root.get("applicationId").in(ids);
            }
            case ADMINISTRATOR, AUDITOR -> (root, query, cb) -> cb.conjunction();
            default -> throw new org.springframework.security.access.AccessDeniedException("Utilization workspace access is restricted");
        };
        if (applicationId != null) {
            scope = scope.and((root, query, cb) -> cb.equal(root.get("applicationId"), applicationId));
        }
        if (status != null) {
            scope = scope.and((root, query, cb) -> cb.and(cb.equal(root.get("verificationStatus"), status),
                    cb.or(cb.isNull(root.get("category")), cb.notEqual(root.get("category"), "STAGE_DISBURSEMENT"))));
        }
        var result = fundUtilizationRepository.findAll(scope, page);
        var totals = approvedTotals(result.getContent());
        return result.map(record -> responseWithStageTotals(record, totals));
    }

    public FundUtilizationResponse submit(RecordUtilizationRequest request,
                                          com.sgdts.sgdts.security.AccountPrincipal actor) {
        if (actor == null || switch (actor.role()) {
            case BENEFICIARY, FINANCE_OFFICER, ADMINISTRATOR -> false;
            default -> true;
        }) {
            throw new org.springframework.security.access.AccessDeniedException("Utilization reporting is restricted");
        }
        access.requireRead(request.getApplicationId(), actor);
        if (request.getDisbursementStageId() == null) {
            throw new BusinessException("Select a disbursed stage for the submission");
        }
        if (request.getEvidenceDocumentId() != null && documents
                .findByIdAndApplicationId(request.getEvidenceDocumentId(), request.getApplicationId())
                .filter(document -> document.isCurrentVersion())
                .isEmpty()) {
            throw new BusinessException("Attach a current document from this application");
        }
        request.setRecordedBy(actor.officerId() != null ? actor.officerId()
                : actor.beneficiaryId() != null ? actor.beneficiaryId().toString() : actor.email());
        var result = recordUtilization(request);
        audit.record(actor, "UTILIZATION_SUBMITTED", "FUND_UTILIZATION", result.getId(),
                result.getApplicationId(), null, "SUCCESS", null);
        return result;
    }

    public FundUtilizationResponse decide(UUID id, boolean approved, String reason,
                                          com.sgdts.sgdts.security.AccountPrincipal actor) {
        if (actor == null || actor.role() != com.sgdts.sgdts.security.SgdtsRole.FINANCE_OFFICER
                || actor.officerId() == null) {
            throw new org.springframework.security.access.AccessDeniedException("Only an assigned Finance Officer may decide utilization");
        }
        var submission = findUtilization(id);
        access.requireRead(submission.getApplicationId(), actor);
        if ("STAGE_DISBURSEMENT".equals(submission.getCategory())
                || submission.getVerificationStatus() != UtilizationVerificationStatus.PENDING) {
            throw new com.sgdts.sgdts.common.ConflictException("Only pending utilization submissions may be reviewed");
        }
        if (actor.officerId().equalsIgnoreCase(submission.getRecordedBy())) {
            throw new org.springframework.security.access.AccessDeniedException("Submitters cannot decide their own utilization");
        }
        if (reason == null || reason.isBlank() || reason.length() > 1000) {
            throw new BusinessException("Enter a decision reason of up to 1000 characters");
        }
        submission.setVerificationStatus(approved ? UtilizationVerificationStatus.VERIFIED : UtilizationVerificationStatus.REJECTED);
        submission.setReviewedBy(actor.officerId());
        submission.setReviewedAt(java.time.LocalDateTime.now());
        submission.setReviewReason(reason.trim());
        audit.record(actor, approved ? "UTILIZATION_APPROVED" : "UTILIZATION_REJECTED",
                "FUND_UTILIZATION", id, submission.getApplicationId(), reason, "SUCCESS", null);
        return FundUtilizationResponse.from(fundUtilizationRepository.save(submission));
    }

    public FundUtilizationResponse recordUtilization(RecordUtilizationRequest request) {
        // Validate application exists
        applicationService.findApplication(request.getApplicationId());

        if (request.getAmountUtilized() == null || request.getAmountUtilized().compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Amount utilized cannot be negative");
        }

        if ("STAGE_DISBURSEMENT".equalsIgnoreCase(request.getCategory()))
            throw new BusinessException("Stage allocations are created by successful payments");
        BigDecimal disbursed = request.getAmountDisbursed();
        if (request.getDisbursementStageId() != null) {
            var stageId = request.getDisbursementStageId();
            var allocation = fundUtilizationRepository.lockAllocation(stageId)
                    .orElseThrow(() -> new BusinessException("This stage has no recorded disbursement"));
            if (!allocation.getApplicationId().equals(request.getApplicationId()))
                throw new BusinessException("Stage belongs to a different application");
            disbursed = allocation.getAmountDisbursed();
            if (fundUtilizationRepository.utilizedByStage(stageId).add(request.getAmountUtilized()).compareTo(disbursed) > 0)
                throw new BusinessException("Cumulative utilization cannot exceed amount disbursed");
        }
        if (disbursed == null) {
            disbursed = request.getAmountUtilized();
        }

        if (disbursed.compareTo(BigDecimal.ZERO) < 0) {
            throw new BusinessException("Amount disbursed cannot be negative");
        }

        if (request.getAmountUtilized().compareTo(disbursed) > 0) {
            throw new BusinessException("Amount utilized (" + request.getAmountUtilized()
                    + ") cannot exceed amount disbursed (" + disbursed + ")");
        }

        FundUtilization utilization = FundUtilization.builder()
                .applicationId(request.getApplicationId())
                .disbursementStageId(request.getDisbursementStageId())
                .amountDisbursed(disbursed)
                .amountUtilized(request.getAmountUtilized())
                .utilizationDate(request.getUtilizationDate() != null ? request.getUtilizationDate() : LocalDate.now())
                .category(request.getCategory())
                .description(request.getDescription())
                .recordedBy(request.getRecordedBy())
                .evidenceDocumentId(request.getEvidenceDocumentId())
                .verificationStatus(UtilizationVerificationStatus.PENDING)
                .build();

        FundUtilization saved = fundUtilizationRepository.save(utilization);
        log.info("Recorded fund utilization id={} for application={}", saved.getId(), saved.getApplicationId());
        return FundUtilizationResponse.from(saved);
    }

    public FundUtilization recordStageDisbursement(UUID applicationId, UUID stageId, BigDecimal amountDisbursed) {
        FundUtilization utilization = FundUtilization.builder()
                .applicationId(applicationId)
                .disbursementStageId(stageId)
                .amountDisbursed(amountDisbursed)
                .amountUtilized(BigDecimal.ZERO)
                .utilizationDate(LocalDate.now())
                .category("STAGE_DISBURSEMENT")
                .description("Initial disbursement allocation for stage " + stageId)
                .verificationStatus(UtilizationVerificationStatus.PENDING)
                .recordedBy("SYSTEM")
                .build();

        return fundUtilizationRepository.save(utilization);
    }

    @Transactional(readOnly = true)
    public FundUtilizationResponse getUtilization(UUID id) {
        return FundUtilizationResponse.from(findUtilization(id));
    }

    @Transactional(readOnly = true)
    public FundUtilization findUtilization(UUID id) {
        return fundUtilizationRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("FundUtilization", id));
    }

    @Transactional(readOnly = true)
    public List<FundUtilizationResponse> listByApplication(UUID applicationId) {
        var records = fundUtilizationRepository.findByApplicationId(applicationId);
        var totals = approvedTotals(records);
        return records.stream().map(record -> responseWithStageTotals(record, totals)).toList();
    }

    private java.util.Map<UUID, BigDecimal> approvedTotals(List<FundUtilization> records) {
        var ids = records.stream().map(FundUtilization::getDisbursementStageId)
                .filter(java.util.Objects::nonNull).distinct().toList();
        if (ids.isEmpty()) return java.util.Map.of();
        return fundUtilizationRepository.approvedByStages(ids).stream().collect(java.util.stream.Collectors.toMap(
                FundUtilizationRepository.StageTotals::getStageId, FundUtilizationRepository.StageTotals::getApproved));
    }

    private FundUtilizationResponse responseWithStageTotals(FundUtilization record, java.util.Map<UUID, BigDecimal> totals) {
        var response = FundUtilizationResponse.from(record);
        if (record.getDisbursementStageId() != null) {
            var approved = totals.getOrDefault(record.getDisbursementStageId(), BigDecimal.ZERO);
            var disbursed = record.getAmountDisbursed();
            response.setStageApprovedAmount(approved);
            response.setStageRemainingBalance(disbursed.subtract(approved));
            response.setStageApprovedPercentage(disbursed.signum() == 0 ? BigDecimal.ZERO.setScale(2)
                    : approved.movePointRight(2).divide(disbursed, 2, RoundingMode.HALF_UP));
        }
        return response;
    }

    @Transactional(readOnly = true)
    public List<FundUtilizationResponse> listByStage(UUID stageId) {
        var records = fundUtilizationRepository.findByDisbursementStageId(stageId);
        var totals = approvedTotals(records);
        return records.stream().map(record -> responseWithStageTotals(record, totals)).toList();
    }

    @Transactional(readOnly = true)
    public UtilizationSummaryResponse getSummary(UUID applicationId) {
        BigDecimal totalDisbursed;
        BigDecimal totalUtilized;
        long recordCount;

        if (applicationId != null) {
            totalDisbursed = fundUtilizationRepository.sumAmountDisbursedByApplicationId(applicationId);
            totalUtilized = fundUtilizationRepository.sumAmountUtilizedByApplicationId(applicationId);
            recordCount = fundUtilizationRepository.countByApplicationId(applicationId);
        } else {
            totalDisbursed = fundUtilizationRepository.sumTotalAmountDisbursed();
            totalUtilized = fundUtilizationRepository.sumTotalAmountUtilized();
            recordCount = fundUtilizationRepository.count();
        }

        BigDecimal percentage = BigDecimal.ZERO;
        if (totalDisbursed != null && totalDisbursed.compareTo(BigDecimal.ZERO) > 0 && totalUtilized != null) {
            percentage = totalUtilized.multiply(BigDecimal.valueOf(100))
                    .divide(totalDisbursed, 2, RoundingMode.HALF_UP);
        }

        BigDecimal pending = BigDecimal.ZERO;
        if (totalDisbursed != null && totalUtilized != null) {
            pending = totalDisbursed.subtract(totalUtilized).max(BigDecimal.ZERO);
        }

        return UtilizationSummaryResponse.builder()
                .totalDisbursed(totalDisbursed != null ? totalDisbursed : BigDecimal.ZERO)
                .totalUtilized(totalUtilized != null ? totalUtilized : BigDecimal.ZERO)
                .utilizationPercentage(percentage)
                .pendingUtilization(pending)
                .recordCount(recordCount)
                .build();
    }
}
