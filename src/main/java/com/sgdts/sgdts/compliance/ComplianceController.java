package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.compliance.dto.*;
import com.sgdts.sgdts.security.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import com.sgdts.sgdts.common.PagedResponse;

@RestController @RequestMapping("/api/v1") @RequiredArgsConstructor
public class ComplianceController {
    private final ComplianceService complianceService;
    private final NonComplianceService nonComplianceService;
    private final ApplicationAccessService applicationAccess;
    private final ComplianceReminderLogRepository reminders;
    private final ComplianceRequirementRepository requirements;
    private final NonComplianceFlagRepository flags;
    private final java.time.Clock clock;
    private final ComplianceReminderSettings settings;

    @org.springframework.beans.factory.annotation.Value("${sgdts.compliance.interval-ms:3600000}")
    private long intervalMillis;

    @PostMapping("/compliance")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> createRequirement(@Valid @RequestBody CreateComplianceRequirementRequest request,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Compliance requirement created successfully",complianceService.createRequirement(request,actor)));}

    @GetMapping("/schemes/{schemeId}/compliance-requirements")
    public ResponseEntity<ApiResponse<List<SchemeComplianceRequirement>>> schemeRequirements(@PathVariable UUID schemeId,@AuthenticationPrincipal AccountPrincipal actor){if(actor==null||!(actor.role()==SgdtsRole.ADMINISTRATOR||actor.role()==SgdtsRole.AUDITOR))throw new AccessDeniedException("Administrator or auditor role is required");return ResponseEntity.ok(ApiResponse.success(complianceService.schemeConfiguration(schemeId)));}
    @PutMapping("/schemes/{schemeId}/compliance-requirements")
    public ResponseEntity<ApiResponse<List<SchemeComplianceRequirement>>> configureScheme(@PathVariable UUID schemeId,@Valid @RequestBody SchemeComplianceConfigurationRequest request,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.ok(ApiResponse.success("Versioned scheme compliance configuration saved for future applications",complianceService.configureScheme(schemeId,request,actor)));}

    @GetMapping("/compliance/{id}")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> getRequirement(@PathVariable UUID id,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireRead(req.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success(forActor(complianceService.getRequirement(id), actor)));}

    @GetMapping("/applications/{applicationId}/compliance")
    public ResponseEntity<ApiResponse<List<ComplianceRequirementResponse>>> listByApplication(@PathVariable UUID applicationId,@AuthenticationPrincipal AccountPrincipal actor){applicationAccess.requireRead(applicationId,actor);return ResponseEntity.ok(ApiResponse.success(complianceService.listByApplication(applicationId).stream().map(item -> forActor(item, actor)).toList()));}

    @GetMapping("/disbursement-stages/{stageId}/compliance")
    public ResponseEntity<ApiResponse<List<ComplianceRequirementResponse>>> listByStage(@PathVariable UUID stageId,@AuthenticationPrincipal AccountPrincipal actor){var rows=complianceService.listByStage(stageId);if(rows.isEmpty()){if(actor==null||!(actor.role()==SgdtsRole.FINANCE_OFFICER||actor.role()==SgdtsRole.ADMINISTRATOR||actor.role()==SgdtsRole.AUDITOR))throw new AccessDeniedException("Stage compliance is not available to this account");}else rows.forEach(r->applicationAccess.requireRead(r.getApplicationId(),actor));return ResponseEntity.ok(ApiResponse.success(rows));}

    @PostMapping("/compliance/{id}/submit")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> submitCompliance(@PathVariable UUID id,@Valid @RequestBody SubmitComplianceRequest request,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireBeneficiary(req.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success("Compliance submitted successfully",forActor(complianceService.submitCompliance(id,request,actor), actor)));}

    @PostMapping("/compliance/{id}/review")
    public ApiResponse<ComplianceRequirementResponse> startReview(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(complianceService.startReview(id, actor));
    }

    @PostMapping("/compliance/{id}/verify")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> verifyCompliance(@PathVariable UUID id,@Valid @RequestBody VerifyComplianceRequest request,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireRead(req.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success("Compliance decision recorded",complianceService.verifyCompliance(id,request,actor)));}

    @PostMapping("/compliance/{id}/reject")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> rejectCompliance(@PathVariable UUID id,@RequestParam String remarks,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireRead(req.getApplicationId(),actor);var request=VerifyComplianceRequest.builder().approved(false).remarks(remarks).build();return ResponseEntity.ok(ApiResponse.success("Compliance requirement rejected",complianceService.verifyCompliance(id,request,actor)));}

    @PostMapping("/compliance/{id}/waive")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> waiveCompliance(@PathVariable UUID id,@RequestBody WaiverRequest request,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.ok(ApiResponse.success("Compliance requirement waived",complianceService.waiveCompliance(id,request.reason(),actor)));}

    @GetMapping("/compliance/overdue")
    public ApiResponse<List<ComplianceRequirementResponse>> listOverdue(@AuthenticationPrincipal AccountPrincipal actor) {
        requireComplianceOfficer(actor);
        return ApiResponse.success(complianceService.listOverdue(actor));
    }

    @GetMapping("/compliance/review-queue")
    public ApiResponse<PagedResponse<ComplianceRequirementResponse>> reviewQueue(
            @AuthenticationPrincipal AccountPrincipal actor, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "25") int size) {
        validatePage(page, size);
        var ids = applicationAccess.assignedApplicationIds(actor);
        var pageable = PageRequest.of(page, size, Sort.by("dueDate", "id"));
        if (ids.isEmpty()) {
            return ApiResponse.success(PagedResponse.of(List.of(), page, size, 0, 0));
        }
        var queue = requirements.reviewQueue(ids,
                List.of(ComplianceStatus.SUBMITTED, ComplianceStatus.UNDER_REVIEW), pageable);
        return ApiResponse.success(PagedResponse.from(queue.map(ComplianceRequirementResponse::from)));
    }

    public record Monitoring(long outstanding, long overdue, java.util.Map<NonComplianceSeverity, Long> activeFlags,
                             long reminderCount, long failedReminders, long intervalMillis, boolean remindersEnabled, List<RegionalMonitoring> regions) {}

    public record RegionalMonitoring(String region, long outstanding, long overdue) {}

    public record ReminderSettingsRequest(@jakarta.validation.constraints.NotNull Boolean enabled) {}

    @PutMapping("/compliance/reminder-settings")
    public ApiResponse<Boolean> configureReminders(@Valid @RequestBody ReminderSettingsRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(settings.update(request.enabled(), actor));
    }

    @GetMapping("/compliance/monitoring")
    public ApiResponse<Monitoring> monitoring(@AuthenticationPrincipal AccountPrincipal actor) {
        requireAuditViewer(actor);
        var closed = List.of(ComplianceStatus.VERIFIED, ComplianceStatus.WAIVED);
        var severities = new java.util.EnumMap<NonComplianceSeverity, Long>(NonComplianceSeverity.class);
        for (var severity : NonComplianceSeverity.values()) {
            severities.put(severity, flags.countByStatusNotAndSeverity(NonComplianceFlagStatus.RESOLVED, severity));
        }
        var today = java.time.LocalDate.now(clock);
        var regions = requirements.regionalCompliance(today, closed).stream()
                .map(row -> new RegionalMonitoring(row.getRegion(), row.getOutstanding(), row.getOverdue())).toList();
        return ApiResponse.success(new Monitoring(requirements.countByStatusNotIn(closed),
                requirements.countByDueDateLessThanAndStatusNotIn(today, closed), severities,
                reminders.count(), reminders.countByDeliveryStatus("FAILED"), intervalMillis, settings.enabled(), regions));
    }

    @GetMapping("/compliance/requirements")
    public ResponseEntity<ApiResponse<PagedResponse<ComplianceRequirementResponse>>> listAllRequirements(@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="50")int size){requireAuditViewer(actor);validatePage(page,size);var result=requirements.findAllByOrderByDueDateAsc(PageRequest.of(page,size,Sort.by("dueDate").ascending())).map(ComplianceRequirementResponse::from);return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(result)));}

    @GetMapping("/non-compliance")
    public ResponseEntity<ApiResponse<PagedResponse<NonComplianceFlagResponse>>> listAllFlags(@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="50")int size){requireAuditViewer(actor);validatePage(page,size);var result=flags.findAllByOrderByCreatedAtDesc(PageRequest.of(page,size)).map(NonComplianceFlagResponse::from);return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(result)));}

    @GetMapping("/compliance/reminder-logs")
    public ResponseEntity<ApiResponse<PagedResponse<ComplianceReminderLog>>> listAllReminders(@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="50")int size){requireAuditViewer(actor);validatePage(page,size);return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(reminders.findAllByOrderBySentAtDesc(PageRequest.of(page,size)))));}

    @GetMapping("/applications/{applicationId}/non-compliance")
    public ResponseEntity<ApiResponse<List<NonComplianceFlagResponse>>> listNonCompliance(@PathVariable UUID applicationId,@AuthenticationPrincipal AccountPrincipal actor){applicationAccess.requireRead(applicationId,actor);var result = nonComplianceService.listByApplication(applicationId);
        if (actor != null && actor.role() == SgdtsRole.BENEFICIARY) result.forEach(item -> {
            item.setResolvedBy(null);
            item.setResolutionDetails(null);
            item.setReason(null);
        });
        return ResponseEntity.ok(ApiResponse.success(result));}

    @PostMapping("/non-compliance/{flagId}/escalate")
    public ApiResponse<NonComplianceFlagResponse> escalate(@PathVariable UUID flagId,
            @Valid @RequestBody ResolveFlagRequest request, @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(nonComplianceService.escalate(flagId, request.reason(), actor));
    }

    @PostMapping("/non-compliance/{flagId}/resolve")
    public ResponseEntity<ApiResponse<NonComplianceFlagResponse>> resolveFlag(@PathVariable UUID flagId,@Valid @RequestBody ResolveFlagRequest request,@AuthenticationPrincipal AccountPrincipal actor){requireComplianceOfficer(actor);var flag=nonComplianceService.findFlag(flagId);applicationAccess.requireRead(flag.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success("Non-compliance flag resolved",nonComplianceService.resolveFlag(flagId,request.reason(),actor)));}

    @GetMapping("/compliance/{id}/reminders")
    public ResponseEntity<ApiResponse<List<ComplianceReminderLog>>> reminderHistory(@PathVariable UUID id,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireRead(req.getApplicationId(),actor);if (actor != null && actor.role() == SgdtsRole.BENEFICIARY) throw new AccessDeniedException("Delivery logs are restricted. View your notifications instead.");return ResponseEntity.ok(ApiResponse.success(reminders.findByRequirementId(id)));}

    private ComplianceRequirementResponse forActor(ComplianceRequirementResponse item, AccountPrincipal actor) {
        if (actor != null && actor.role() == SgdtsRole.BENEFICIARY) {
            item.setVerifiedBy(null);
            item.setSubmittedBy(null);
            if (item.getStatus() != ComplianceStatus.REJECTED && item.getStatus() != ComplianceStatus.SUBMITTED) {
                item.setRemarks(null);
            }
        }
        return item;
    }

    private void requireComplianceOfficer(AccountPrincipal actor){if(actor==null||!(actor.role()==SgdtsRole.FIELD_OFFICER||actor.role()==SgdtsRole.FIELD_VERIFICATION_OFFICER||actor.role()==SgdtsRole.DISTRICT_OFFICER||actor.role()==SgdtsRole.SANCTIONING_OFFICER||actor.role()==SgdtsRole.FINANCE_OFFICER||actor.role()==SgdtsRole.ADMINISTRATOR))throw new AccessDeniedException("An authorized compliance officer is required");}
    private void requireAuditViewer(AccountPrincipal actor){if(actor==null||!(actor.role()==SgdtsRole.ADMINISTRATOR||actor.role()==SgdtsRole.AUDITOR))throw new AccessDeniedException("Administrator or auditor role is required");}
    private void validatePage(int page,int size){if(page<0||size<1||size>100)throw new com.sgdts.sgdts.common.BusinessException("Invalid page request");}
    public record WaiverRequest(String reason){}
    public record ResolveFlagRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 1000) String reason){}
}
