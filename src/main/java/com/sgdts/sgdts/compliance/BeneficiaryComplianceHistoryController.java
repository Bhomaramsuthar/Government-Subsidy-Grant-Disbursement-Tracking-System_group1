package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.audit.OperationalAuditRepository;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/applications/{id}/compliance-history")
@RequiredArgsConstructor
public class BeneficiaryComplianceHistoryController {
    private final ApplicationAccessService access;
    private final OperationalAuditRepository audit;
    private static final List<String> ACTIONS = List.of("COMPLIANCE_SUBMITTED", "COMPLIANCE_REVIEW_STARTED",
            "COMPLIANCE_VERIFIED", "COMPLIANCE_REJECTED", "COMPLIANCE_WAIVED");

    @GetMapping
    public ApiResponse<List<Entry>> list(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireBeneficiary(id, actor);
        return ApiResponse.success(audit.findByApplicationIdAndActionInOrderByOccurredAtAsc(id, ACTIONS).stream()
                .map(event -> new Entry(event.getId(), event.getResourceId(), event.getAction(), event.getOccurredAt(),
                        "COMPLIANCE_SUBMITTED".equals(event.getAction()) ? evidence(event.getSafeDetails()) : null,
                        "COMPLIANCE_SUBMITTED".equals(event.getAction()) ? event.getReason() : null))
                .toList());
    }

    private UUID evidence(String details) {
        String prefix = "evidenceDocumentId=";
        if (details == null || !details.startsWith(prefix)) return null;
        try {
            return UUID.fromString(details.substring(prefix.length()));
        } catch (IllegalArgumentException invalid) {
            return null;
        }
    }

    public record Entry(UUID id, UUID requirementId, String action, LocalDateTime at, UUID evidenceDocumentId, String notes) {}
}
