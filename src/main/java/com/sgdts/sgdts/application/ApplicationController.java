package com.sgdts.sgdts.application;

import com.sgdts.sgdts.application.dto.ApplicationResponse;
import com.sgdts.sgdts.application.dto.CreateApplicationRequest;
import com.sgdts.sgdts.application.dto.UpdateApplicationRequest;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.PagedResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import com.sgdts.sgdts.security.SgdtsRole;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.beans.factory.annotation.Autowired;

@RestController
@RequestMapping("/api/v1/applications")
@RequiredArgsConstructor
public class ApplicationController {

    private final ApplicationService applicationService;
    @Autowired private ApplicationAccessService access;

    @PostMapping
    public ResponseEntity<ApiResponse<ApplicationResponse>> createDraft(
            @Valid @RequestBody CreateApplicationRequest request,
            @AuthenticationPrincipal AccountPrincipal principal) {
        if(principal.role()!=SgdtsRole.ADMINISTRATOR && (principal.role()!=SgdtsRole.BENEFICIARY
                || principal.beneficiaryId()==null || !principal.beneficiaryId().equals(request.getBeneficiaryId()))) {
            throw new org.springframework.security.access.AccessDeniedException("Applications can only be created for the authenticated beneficiary");
        }
        ApplicationResponse response = applicationService.createDraft(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Application draft created", response));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<ApplicationResponse>> getApplication(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireRead(id,principal);
        return ResponseEntity.ok(ApiResponse.success(applicationService.getApplication(id)));
    }

    @GetMapping("/{id}/status")
    public ResponseEntity<ApiResponse<ApplicationResponse>> getApplicationStatus(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireRead(id,principal);
        return ResponseEntity.ok(ApiResponse.success(applicationService.getApplicationStatus(id)));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<ApplicationResponse>>> listApplications(
            @RequestParam(required = false) UUID beneficiaryId,
            @RequestParam(required = false) UUID schemeId,
            @RequestParam(required = false) ApplicationStatus status,
            @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
            @RequestParam(defaultValue = "20") @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) int size,
            @AuthenticationPrincipal AccountPrincipal principal) {
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<ApplicationResponse> result = access.listScoped(principal,beneficiaryId,schemeId,status,pageable)
                .map(ApplicationResponse::from);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(result)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<ApplicationResponse>> updateDraft(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateApplicationRequest request,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireBeneficiary(id,principal);
        return ResponseEntity.ok(ApiResponse.success(applicationService.updateDraft(id, request)));
    }

    @PostMapping("/{id}/submit")
    public ResponseEntity<ApiResponse<ApplicationResponse>> submitApplication(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireBeneficiary(id,principal);
        return ResponseEntity.ok(ApiResponse.success("Application submitted", applicationService.submitApplication(id)));
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<ApiResponse<ApplicationResponse>> cancelApplication(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireBeneficiary(id,principal);
        return ResponseEntity.ok(ApiResponse.success("Application cancelled", applicationService.cancelApplication(id)));
    }
}
