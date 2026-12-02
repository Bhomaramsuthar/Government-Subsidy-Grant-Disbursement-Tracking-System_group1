package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.security.AccountPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/applications/{applicationId}/clarifications")
@RequiredArgsConstructor
public class BeneficiaryClarificationController {
    private final BeneficiaryClarificationService service;

    @GetMapping
    public ApiResponse<List<BeneficiaryClarificationService.View>> list(@PathVariable UUID applicationId,
            @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(service.list(applicationId, actor));
    }

    @PostMapping("/{id}/response")
    public ApiResponse<BeneficiaryClarificationService.View> respond(@PathVariable UUID applicationId, @PathVariable UUID id,
            @Valid @RequestBody Response body, @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(service.respond(applicationId, id, body.response(), body.evidenceDocumentId(), actor));
    }

    public record Response(@NotBlank @Size(max = 4000) String response, UUID evidenceDocumentId) {}
}
