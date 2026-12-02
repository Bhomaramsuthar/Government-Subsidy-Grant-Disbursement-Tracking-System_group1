package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.application.ApplicationService;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.disbursement.DisbursementPlanRepository;
import com.sgdts.sgdts.eligibility.EligibilityAssessmentRepository;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import com.sgdts.sgdts.verification.VerificationTaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/applications/{id}/timeline")
@RequiredArgsConstructor
public class BeneficiaryTimelineController {
    private final ApplicationAccessService access;
    private final ApplicationService applications;
    private final EligibilityAssessmentRepository assessments;
    private final VerificationTaskRepository tasks;
    private final DisbursementPlanRepository plans;
    private final com.sgdts.sgdts.audit.OperationalAuditRepository audit;
    private final com.sgdts.sgdts.utilization.FundUtilizationService utilization;

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<Timeline> get(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireBeneficiary(id, actor);
        var application = applications.findApplication(id);
        var events = new ArrayList<Event>();
        application.getStatusHistory().forEach(entry -> {
            var parts = entry.split(":", 2);
            if (parts.length != 2) return;
            try {
                var status = com.sgdts.sgdts.application.ApplicationStatus.valueOf(parts[0]);
                add(events, status == com.sgdts.sgdts.application.ApplicationStatus.DRAFT ? "DRAFT_CREATED" : status.name(), LocalDateTime.parse(parts[1]));
            } catch (IllegalArgumentException | java.time.format.DateTimeParseException ignored) {
                // Historical entries outside the current status format cannot be displayed.
            }
        });
        var outcome = assessments.findByApplicationId(id).map(assessment -> {
            add(events, "ELIGIBILITY_ASSESSED", assessment.getAssessedAt());
            return assessment.getOutcome().name();
        }).orElse(null);
        tasks.findByApplicationId(id).forEach(task -> {
            switch (task.getStage()) {
                case FIELD_VERIFICATION -> {
                    add(events, "VERIFICATION_ASSIGNED", task.getAssignedAt());
                    add(events, "FIELD_VERIFICATION_COMPLETED", task.getCompletedAt());
                }
                case DISTRICT_REVIEW -> add(events, "DISTRICT_REVIEW_COMPLETED", task.getCompletedAt());
                case SENIOR_APPROVAL -> add(events, "SANCTION_DECISION_RECORDED", task.getCompletedAt());
                case FINANCE_REVIEW -> {
                    if (task.getDecision() == com.sgdts.sgdts.verification.Decision.APPROVE || task.getCompletedAt() != null
                            && application.getStatus() == com.sgdts.sgdts.application.ApplicationStatus.APPROVED) {
                        add(events, "FINANCE_REVIEW_COMPLETED", task.getCompletedAt());
                    }
                }
                default -> { }
            }
        });
        plans.findByApplicationId(id).ifPresent(plan -> add(events, "DISBURSEMENT_PLAN_ACTIVATED", plan.getActivatedAt()));

        audit.findByApplicationIdAndActionInOrderByOccurredAtAsc(id, List.of(
                "COMPLIANCE_SUBMITTED", "COMPLIANCE_VERIFIED", "COMPLIANCE_REJECTED", "COMPLIANCE_WAIVED",
                "PAYMENT_SUCCESS", "PAYMENT_FAILED")).forEach(event -> add(events, event.getAction(), event.getOccurredAt()));
        utilization.listByApplication(id).forEach(item -> {
            if (!"STAGE_DISBURSEMENT".equals(item.getCategory())) {
                add(events, "UTILIZATION_RECORDED", item.getCreatedAt());
            }
        });
        return ApiResponse.success(new Timeline(outcome, events.stream().distinct().sorted(Comparator.comparing(Event::at)).toList()));
    }

    private void add(List<Event> events, String label, LocalDateTime at) {
        if (at != null) events.add(new Event(label, at));
    }

    public record Timeline(String eligibilityOutcome, List<Event> events) {}
    public record Event(String label, LocalDateTime at) {}
}
