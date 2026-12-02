package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.application.ApplicationStatus;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.compliance.ComplianceRequirementRepository;
import com.sgdts.sgdts.disbursement.PaymentJobRepository;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.SgdtsRole;
import com.sgdts.sgdts.utilization.FundUtilizationRepository;
import com.sgdts.sgdts.verification.SanctionOrderRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.util.List;

@RestController
@RequestMapping("/api/v1/beneficiaries/me/dashboard")
@RequiredArgsConstructor
public class BeneficiaryDashboardController {
    private final ApplicationRepository applications;
    private final SanctionOrderRepository sanctions;
    private final PaymentJobRepository payments;
    private final FundUtilizationRepository utilization;
    private final ComplianceRequirementRepository compliance;
    private final com.sgdts.sgdts.verification.BeneficiaryClarificationRepository clarifications;

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<Dashboard> get(@AuthenticationPrincipal AccountPrincipal actor) {
        if (actor.role() != SgdtsRole.BENEFICIARY || actor.beneficiaryId() == null) {
            throw new AccessDeniedException("Beneficiary account required");
        }
        var id = actor.beneficiaryId();
        return ApiResponse.success(new Dashboard(
                applications.countByBeneficiaryIdAndSubmittedAtIsNotNull(id),
                applications.countByBeneficiaryIdAndStatusIn(id, List.of(ApplicationStatus.SUBMITTED,
                        ApplicationStatus.ELIGIBILITY_REVIEW, ApplicationStatus.UNDER_VERIFICATION)),
                applications.countByBeneficiaryIdAndStatusIn(id, List.of(ApplicationStatus.RETURNED_FOR_CORRECTION))
                        + clarifications.countAwaitingBeneficiary(id, java.time.LocalDateTime.now()),
                applications.countByBeneficiaryIdAndStatusIn(id, List.of(ApplicationStatus.APPROVED)),
                applications.countByBeneficiaryIdAndStatusIn(id, List.of(ApplicationStatus.REJECTED)),
                zeroIfMissing(sanctions.totalForBeneficiary(id)), zeroIfMissing(payments.successfulTotal(id)),
                zeroIfMissing(utilization.reportedTotal(id)), compliance.pendingForBeneficiary(id)));
    }

    private BigDecimal zeroIfMissing(BigDecimal amount) {
        return amount == null ? BigDecimal.ZERO : amount;
    }

    public record Dashboard(long submitted, long underReview, long requiresAction, long approved, long rejected,
                            BigDecimal sanctioned, BigDecimal disbursed, BigDecimal reportedUtilization,
                            long pendingCompliance) {}
}
