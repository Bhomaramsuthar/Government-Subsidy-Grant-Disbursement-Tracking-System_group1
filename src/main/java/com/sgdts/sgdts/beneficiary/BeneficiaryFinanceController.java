package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.disbursement.*;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import com.sgdts.sgdts.security.SgdtsRole;
import com.sgdts.sgdts.utilization.FundUtilizationService;
import com.sgdts.sgdts.utilization.dto.UtilizationSummaryResponse;
import com.sgdts.sgdts.verification.SanctionOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@RestController
@RequestMapping("/api/v1/applications/{id}/beneficiary-finance")
@RequiredArgsConstructor
public class BeneficiaryFinanceController {
    private final ApplicationAccessService access;
    private final SanctionOrderRepository orders;
    private final DisbursementPlanRepository plans;
    private final DisbursementStageRepository stages;
    private final PaymentJobRepository jobs;
    private final FundUtilizationService utilization;

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<Finance> get(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        if (actor.role() != SgdtsRole.BENEFICIARY) throw new AccessDeniedException("Beneficiary account required");
        access.requireRead(id, actor);

        var sanction = orders.findByApplicationId(id).map(o -> new Sanction(o.getOrderReference(),
                o.getSanctionedAmount(), o.getSanctionedAt(), o.getValidatedAt())).orElse(null);
        var plan = plans.findByApplicationId(id).orElse(null);
        var paymentByStage = jobs.findByApplicationId(id).stream()
                .collect(Collectors.toMap(PaymentJob::getStageId, Function.identity()));
        var schedule = plan == null ? List.<Stage>of() : stages.findByPlanIdOrderByStageNumberAsc(plan.getId())
                .stream().map(stage -> Stage.from(stage, paymentByStage.get(stage.getId()))).toList();
        var paid = schedule.stream().filter(s -> s.paymentStatus() == PaymentJobStatus.SUCCESS)
                .map(s -> paymentByStage.get(s.id()).getAmount()).reduce(BigDecimal.ZERO, BigDecimal::add);
        var sanctioned = plan == null ? (sanction == null ? BigDecimal.ZERO : sanction.amount())
                : plan.getTotalSanctionedAmount();
        var submissions = utilization.listByApplication(id).stream()
                .filter(u -> !"STAGE_DISBURSEMENT".equals(u.getCategory())).map(u -> new Submission(u.getId(),
                u.getAmountUtilized(), u.getVerificationStatus().name(), u.getUtilizationDate())).toList();

        return ApiResponse.success(new Finance(sanction, plan == null ? null : plan.getPlanStatus(),
                plan == null ? null : plan.getActivatedAt(), sanctioned, paid, sanctioned.subtract(paid),
                schedule, utilization.getSummary(id), submissions));
    }

    public record Finance(Sanction sanction, DisbursementStatus planStatus, LocalDateTime activatedAt,
                          BigDecimal sanctioned, BigDecimal paid, BigDecimal remaining, List<Stage> stages,
                          UtilizationSummaryResponse utilization, List<Submission> submissions) {}

    public record Sanction(String reference, BigDecimal amount, LocalDateTime issuedAt, LocalDateTime validatedAt) {}

    public record Submission(UUID id, BigDecimal amount, String status, LocalDate date) {}

    public record Stage(UUID id, String name, BigDecimal amount, LocalDate scheduledDate, String status,
                        PaymentJobStatus paymentStatus, LocalDateTime processedAt, String reference) {
        static Stage from(DisbursementStage stage, PaymentJob job) {
            boolean paid = job != null && job.getStatus() == PaymentJobStatus.SUCCESS;
            String status = stage.getStatus().name();
            if (paid) status = "DISBURSED";
            else if (stage.getStatus() == DisbursementStageStatus.DISBURSED) status = "RELEASE_RECORDED";
            String ref = paid ? job.getTransactionReference() : null;
            if (ref != null && ref.length() > 8) ref = "…" + ref.substring(ref.length() - 8);
            return new Stage(stage.getId(), stage.getStageName(), stage.getAmount(), stage.getScheduledDate(),
                    status, job == null ? null : job.getStatus(), job == null ? null : job.getProcessedAt(), ref);
        }
    }
}
