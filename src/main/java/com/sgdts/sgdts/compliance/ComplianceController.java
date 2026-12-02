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

    @PostMapping("/compliance")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> createRequirement(@Valid @RequestBody CreateComplianceRequirementRequest request,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Compliance requirement created successfully",complianceService.createRequirement(request,actor)));}

    @GetMapping("/schemes/{schemeId}/compliance-requirements")
    public ResponseEntity<ApiResponse<List<SchemeComplianceRequirement>>> schemeRequirements(@PathVariable UUID schemeId,@AuthenticationPrincipal AccountPrincipal actor){if(actor==null||!(actor.role()==SgdtsRole.ADMINISTRATOR||actor.role()==SgdtsRole.AUDITOR))throw new AccessDeniedException("Administrator or auditor role is required");return ResponseEntity.ok(ApiResponse.success(complianceService.schemeConfiguration(schemeId)));}
    @PutMapping("/schemes/{schemeId}/compliance-requirements")
    public ResponseEntity<ApiResponse<List<SchemeComplianceRequirement>>> configureScheme(@PathVariable UUID schemeId,@Valid @RequestBody SchemeComplianceConfigurationRequest request,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.ok(ApiResponse.success("Versioned scheme compliance configuration saved for future applications",complianceService.configureScheme(schemeId,request,actor)));}

    @GetMapping("/compliance/{id}")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> getRequirement(@PathVariable UUID id,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireRead(req.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success(complianceService.getRequirement(id)));}

    @GetMapping("/applications/{applicationId}/compliance")
    public ResponseEntity<ApiResponse<List<ComplianceRequirementResponse>>> listByApplication(@PathVariable UUID applicationId,@AuthenticationPrincipal AccountPrincipal actor){applicationAccess.requireRead(applicationId,actor);return ResponseEntity.ok(ApiResponse.success(complianceService.listByApplication(applicationId)));}

    @GetMapping("/disbursement-stages/{stageId}/compliance")
    public ResponseEntity<ApiResponse<List<ComplianceRequirementResponse>>> listByStage(@PathVariable UUID stageId,@AuthenticationPrincipal AccountPrincipal actor){var rows=complianceService.listByStage(stageId);if(rows.isEmpty()){if(actor==null||!(actor.role()==SgdtsRole.FINANCE_OFFICER||actor.role()==SgdtsRole.ADMINISTRATOR||actor.role()==SgdtsRole.AUDITOR))throw new AccessDeniedException("Stage compliance is not available to this account");}else rows.forEach(r->applicationAccess.requireRead(r.getApplicationId(),actor));return ResponseEntity.ok(ApiResponse.success(rows));}

    @PostMapping("/compliance/{id}/submit")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> submitCompliance(@PathVariable UUID id,@Valid @RequestBody SubmitComplianceRequest request,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireBeneficiary(req.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success("Compliance submitted successfully",complianceService.submitCompliance(id,request,actor)));}

    @PostMapping("/compliance/{id}/verify")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> verifyCompliance(@PathVariable UUID id,@Valid @RequestBody VerifyComplianceRequest request,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireRead(req.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success("Compliance decision recorded",complianceService.verifyCompliance(id,request,actor)));}

    @PostMapping("/compliance/{id}/reject")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> rejectCompliance(@PathVariable UUID id,@RequestParam String remarks,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireRead(req.getApplicationId(),actor);var request=VerifyComplianceRequest.builder().approved(false).remarks(remarks).build();return ResponseEntity.ok(ApiResponse.success("Compliance requirement rejected",complianceService.verifyCompliance(id,request,actor)));}

    @PostMapping("/compliance/{id}/waive")
    public ResponseEntity<ApiResponse<ComplianceRequirementResponse>> waiveCompliance(@PathVariable UUID id,@RequestBody WaiverRequest request,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.ok(ApiResponse.success("Compliance requirement waived",complianceService.waiveCompliance(id,request.reason(),actor)));}

    @GetMapping("/compliance/overdue")
    public ResponseEntity<ApiResponse<List<ComplianceRequirementResponse>>> listOverdue(@AuthenticationPrincipal AccountPrincipal actor){requireComplianceOfficer(actor);var rows=complianceService.listOverdue();rows.forEach(r->applicationAccess.requireRead(r.getApplicationId(),actor));return ResponseEntity.ok(ApiResponse.success(rows));}

    @GetMapping("/compliance/review-queue")
    public ResponseEntity<ApiResponse<PagedResponse<ComplianceRequirementResponse>>> reviewQueue(@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="25")int size){requireComplianceOfficer(actor);validatePage(page,size);var assigned=applicationAccess.listScoped(actor,null,null,null,PageRequest.of(page,size));var items=assigned.getContent().stream().flatMap(a->requirements.findByApplicationId(a.getId()).stream()).filter(r->r.getStatus()==ComplianceStatus.SUBMITTED||r.getStatus()==ComplianceStatus.UNDER_REVIEW||r.getStatus()==ComplianceStatus.OVERDUE).map(ComplianceRequirementResponse::from).toList();return ResponseEntity.ok(ApiResponse.success(PagedResponse.of(items,page,size,assigned.getTotalElements(),assigned.getTotalPages())));}

    @GetMapping("/compliance/requirements")
    public ResponseEntity<ApiResponse<PagedResponse<ComplianceRequirementResponse>>> listAllRequirements(@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="50")int size){requireAuditViewer(actor);validatePage(page,size);var result=requirements.findAllByOrderByDueDateAsc(PageRequest.of(page,size,Sort.by("dueDate").ascending())).map(ComplianceRequirementResponse::from);return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(result)));}

    @GetMapping("/non-compliance")
    public ResponseEntity<ApiResponse<PagedResponse<NonComplianceFlagResponse>>> listAllFlags(@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="50")int size){requireAuditViewer(actor);validatePage(page,size);var result=flags.findAllByOrderByCreatedAtDesc(PageRequest.of(page,size)).map(NonComplianceFlagResponse::from);return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(result)));}

    @GetMapping("/compliance/reminder-logs")
    public ResponseEntity<ApiResponse<PagedResponse<ComplianceReminderLog>>> listAllReminders(@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(defaultValue="0")int page,@RequestParam(defaultValue="50")int size){requireAuditViewer(actor);validatePage(page,size);return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(reminders.findAllByOrderBySentAtDesc(PageRequest.of(page,size)))));}

    @GetMapping("/applications/{applicationId}/non-compliance")
    public ResponseEntity<ApiResponse<List<NonComplianceFlagResponse>>> listNonCompliance(@PathVariable UUID applicationId,@AuthenticationPrincipal AccountPrincipal actor){applicationAccess.requireRead(applicationId,actor);return ResponseEntity.ok(ApiResponse.success(nonComplianceService.listByApplication(applicationId)));}

    @PostMapping("/non-compliance/{flagId}/resolve")
    public ResponseEntity<ApiResponse<NonComplianceFlagResponse>> resolveFlag(@PathVariable UUID flagId,@RequestBody ResolveFlagRequest request,@AuthenticationPrincipal AccountPrincipal actor){requireComplianceOfficer(actor);var flag=nonComplianceService.findFlag(flagId);applicationAccess.requireRead(flag.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success("Non-compliance flag resolved",nonComplianceService.resolveFlag(flagId,request.reason(),actor)));}

    @GetMapping("/compliance/{id}/reminders")
    public ResponseEntity<ApiResponse<List<ComplianceReminderLog>>> reminderHistory(@PathVariable UUID id,@AuthenticationPrincipal AccountPrincipal actor){var req=complianceService.findRequirement(id);applicationAccess.requireRead(req.getApplicationId(),actor);return ResponseEntity.ok(ApiResponse.success(reminders.findByRequirementId(id)));}

    private void requireComplianceOfficer(AccountPrincipal actor){if(actor==null||!(actor.role()==SgdtsRole.FIELD_OFFICER||actor.role()==SgdtsRole.FIELD_VERIFICATION_OFFICER||actor.role()==SgdtsRole.DISTRICT_OFFICER||actor.role()==SgdtsRole.SANCTIONING_OFFICER||actor.role()==SgdtsRole.FINANCE_OFFICER||actor.role()==SgdtsRole.ADMINISTRATOR))throw new AccessDeniedException("An authorized compliance officer is required");}
    private void requireAuditViewer(AccountPrincipal actor){if(actor==null||!(actor.role()==SgdtsRole.ADMINISTRATOR||actor.role()==SgdtsRole.AUDITOR))throw new AccessDeniedException("Administrator or auditor role is required");}
    private void validatePage(int page,int size){if(page<0||size<1||size>100)throw new com.sgdts.sgdts.common.BusinessException("Invalid page request");}
    public record WaiverRequest(String reason){}
    public record ResolveFlagRequest(String reason){}
}
