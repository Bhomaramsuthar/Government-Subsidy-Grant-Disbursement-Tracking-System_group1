package com.sgdts.sgdts.utilization;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.utilization.dto.FundUtilizationResponse;
import com.sgdts.sgdts.utilization.dto.RecordUtilizationRequest;
import com.sgdts.sgdts.utilization.dto.UtilizationSummaryResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.sgdts.sgdts.security.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class FundUtilizationController {

    private final FundUtilizationService utilizationService;
    private final ApplicationAccessService access;
    private final com.sgdts.sgdts.disbursement.DisbursementService plans;

    @GetMapping("/utilization")
    public ApiResponse<com.sgdts.sgdts.common.PagedResponse<FundUtilizationResponse>> list(
            @AuthenticationPrincipal AccountPrincipal actor,
            @RequestParam(required = false) UUID applicationId,
            @RequestParam(required = false) UtilizationVerificationStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new com.sgdts.sgdts.common.BusinessException("Page must be non-negative and size must be between 1 and 100");
        }
        var pageable = org.springframework.data.domain.PageRequest.of(page, size,
                org.springframework.data.domain.Sort.by("createdAt", "id").descending());
        return ApiResponse.success(com.sgdts.sgdts.common.PagedResponse.from(
                utilizationService.list(actor, applicationId, status, pageable).map(item -> forActor(item, actor))));
    }

    @PostMapping("/utilization")
    public ResponseEntity<ApiResponse<FundUtilizationResponse>> recordUtilization(
            @Valid @RequestBody RecordUtilizationRequest request, @AuthenticationPrincipal AccountPrincipal actor) {
        FundUtilizationResponse response = utilizationService.submit(request, actor);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Fund utilization recorded successfully", forActor(response, actor)));
    }

    public record UtilizationDecision(
            @jakarta.validation.constraints.NotNull Boolean approved,
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 1000) String reason) {}

    @PostMapping("/utilization/{id}/decision")
    public ApiResponse<FundUtilizationResponse> decide(@PathVariable UUID id,
            @Valid @RequestBody UtilizationDecision decision, @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(utilizationService.decide(id, decision.approved(), decision.reason(), actor));
    }

    @GetMapping("/utilization/{id}")
    public ResponseEntity<ApiResponse<FundUtilizationResponse>> getUtilization(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireRead(utilizationService.findUtilization(id).getApplicationId(),actor);
        FundUtilizationResponse response = utilizationService.getUtilization(id);
        return ResponseEntity.ok(ApiResponse.success(forActor(response, actor)));
    }

    @GetMapping("/applications/{applicationId}/utilization")
    public ResponseEntity<ApiResponse<List<FundUtilizationResponse>>> listByApplication(
            @PathVariable UUID applicationId, @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireRead(applicationId,actor);
        List<FundUtilizationResponse> response = utilizationService.listByApplication(applicationId).stream()
                .map(item -> forActor(item, actor)).toList();
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/disbursement-stages/{stageId}/utilization")
    public ResponseEntity<ApiResponse<List<FundUtilizationResponse>>> listByStage(
            @PathVariable UUID stageId, @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireRead(plans.findPlan(plans.findStage(stageId).getPlanId()).getApplicationId(),actor);
        List<FundUtilizationResponse> response = utilizationService.listByStage(stageId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    private FundUtilizationResponse forActor(FundUtilizationResponse response, AccountPrincipal actor) {
        if (actor != null && actor.role() == SgdtsRole.BENEFICIARY) {
            response.setRecordedBy(null);
            response.setReviewedBy(null);
        }
        return response;
    }

    @GetMapping("/utilization/summary")
    public ResponseEntity<ApiResponse<UtilizationSummaryResponse>> getSummary(
            @RequestParam(required = false) UUID applicationId, @AuthenticationPrincipal AccountPrincipal actor) {
        if (applicationId != null) access.requireRead(applicationId, actor);
        else if (actor.role() != SgdtsRole.ADMINISTRATOR && actor.role() != SgdtsRole.AUDITOR)
            throw new org.springframework.security.access.AccessDeniedException("A specific application is required");
        UtilizationSummaryResponse response = utilizationService.getSummary(applicationId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
