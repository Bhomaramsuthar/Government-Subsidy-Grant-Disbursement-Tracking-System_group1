package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.PagedResponse;
import com.sgdts.sgdts.verification.dto.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import org.springframework.beans.factory.annotation.Autowired;

@RestController
@RequiredArgsConstructor
public class VerificationController {

    private final VerificationService verificationService;
    @Autowired private ApplicationAccessService applicationAccess;

    // ── Workflow ─────────────────────────────────────────────────────────────

    /** Creates a verification workflow after eligibility review is complete. */
    @PostMapping("/api/v1/verification/workflows")
    public ResponseEntity<ApiResponse<WorkflowResponse>> createWorkflow(
            @Valid @RequestBody CreateWorkflowRequest request) {
        WorkflowResponse response = verificationService.createWorkflow(request.getApplicationId());
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Verification workflow created", response));
    }

    /** Returns the full workflow (with task history) for a given application. */
    @GetMapping("/api/v1/applications/{id}/workflow")
    public ResponseEntity<ApiResponse<WorkflowResponse>> getWorkflow(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        applicationAccess.requireRead(id, principal);
        return ResponseEntity.ok(ApiResponse.success(verificationService.getWorkflow(id)));
    }

    // ── Tasks ─────────────────────────────────────────────────────────────────

    @GetMapping("/api/v1/verification/tasks")
    public ResponseEntity<ApiResponse<PagedResponse<TaskResponse>>> getPendingTasks(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(required = false) String officerId,
            @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
            @RequestParam(defaultValue = "20") @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) int size) {
        Pageable pageable = PageRequest.of(page, size);
        Page<TaskResponse> result = verificationService.officerTasks(resolveOfficerId(principal, officerId),principal.role(),true,pageable);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(result)));
    }

    /** Shared audit history across all officers, including pending, escalated and completed tasks. */
    @GetMapping("/api/v1/verification/history")
    public ResponseEntity<ApiResponse<PagedResponse<TaskResponse>>> getTaskHistory(
            @AuthenticationPrincipal AccountPrincipal principal,
            @RequestParam(required = false) String officerId,
            @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
            @RequestParam(defaultValue = "50") @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) int size) {
        Pageable pageable = PageRequest.of(page, size, org.springframework.data.domain.Sort.by(
                org.springframework.data.domain.Sort.Direction.DESC, "createdAt"));
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(verificationService.officerTasks(resolveOfficerId(principal, officerId),principal.role(),false,pageable))));
    }

    @PostMapping("/api/v1/verification/tasks/{taskId}/decisions")
    public ResponseEntity<ApiResponse<TaskResponse>> recordDecision(
            @PathVariable UUID taskId,
            @AuthenticationPrincipal AccountPrincipal principal,
            @Valid @RequestBody RecordDecisionRequest request) {
        request.setActorId(requireOfficerId(principal));
        TaskResponse response = verificationService.recordDecision(taskId, request, principal);
        return ResponseEntity.ok(ApiResponse.success("Decision recorded", response));
    }

    @PostMapping("/api/v1/verification/tasks/{taskId}/reassign")
    public ResponseEntity<ApiResponse<TaskResponse>> reassignTask(
            @PathVariable UUID taskId,
            @RequestParam String officerId,
            @RequestParam String reason,
            @AuthenticationPrincipal AccountPrincipal principal) {
        if (principal.role() != com.sgdts.sgdts.security.SgdtsRole.FIELD_OFFICER
                && principal.role() != com.sgdts.sgdts.security.SgdtsRole.ADMINISTRATOR) {
            throw new org.springframework.security.access.AccessDeniedException("Only field coordination staff may reassign tasks");
        }
        TaskResponse response = verificationService.reassignTask(taskId, officerId, reason, principal);
        return ResponseEntity.ok(ApiResponse.success("Task reassigned", response));
    }

    private String requireOfficerId(AccountPrincipal principal) {
        if (principal == null || principal.officerId() == null || principal.officerId().isBlank()) {
            throw new org.springframework.security.access.AccessDeniedException("This account has no officer identity");
        }
        return principal.officerId();
    }

    private String resolveOfficerId(AccountPrincipal principal, String requestedOfficerId) {
        String trustedId=requireOfficerId(principal);
        if(requestedOfficerId!=null && !trustedId.equalsIgnoreCase(requestedOfficerId.trim())) {
            throw new org.springframework.security.access.AccessDeniedException("Officer identity cannot be selected by request parameters");
        }
        return trustedId;
    }
}
