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

    @PostMapping("/utilization")
    public ResponseEntity<ApiResponse<FundUtilizationResponse>> recordUtilization(
            @Valid @RequestBody RecordUtilizationRequest request, @AuthenticationPrincipal AccountPrincipal actor) {
        if (actor.role() != SgdtsRole.FINANCE_OFFICER && actor.role() != SgdtsRole.BENEFICIARY && actor.role() != SgdtsRole.ADMINISTRATOR)
            throw new org.springframework.security.access.AccessDeniedException("Utilization reporting is restricted");
        access.requireRead(request.getApplicationId(), actor);
        request.setRecordedBy(actor.officerId() == null ? actor.email() : actor.officerId());
        FundUtilizationResponse response = utilizationService.recordUtilization(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Fund utilization recorded successfully", response));
    }

    @GetMapping("/utilization/{id}")
    public ResponseEntity<ApiResponse<FundUtilizationResponse>> getUtilization(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireRead(utilizationService.findUtilization(id).getApplicationId(),actor);
        FundUtilizationResponse response = utilizationService.getUtilization(id);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/applications/{applicationId}/utilization")
    public ResponseEntity<ApiResponse<List<FundUtilizationResponse>>> listByApplication(
            @PathVariable UUID applicationId, @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireRead(applicationId,actor);
        List<FundUtilizationResponse> response = utilizationService.listByApplication(applicationId);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/disbursement-stages/{stageId}/utilization")
    public ResponseEntity<ApiResponse<List<FundUtilizationResponse>>> listByStage(
            @PathVariable UUID stageId, @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireRead(plans.findPlan(plans.findStage(stageId).getPlanId()).getApplicationId(),actor);
        List<FundUtilizationResponse> response = utilizationService.listByStage(stageId);
        return ResponseEntity.ok(ApiResponse.success(response));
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
