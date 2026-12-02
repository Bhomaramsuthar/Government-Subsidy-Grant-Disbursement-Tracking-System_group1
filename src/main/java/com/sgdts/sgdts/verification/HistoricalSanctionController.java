package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.security.AccountPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

@RestController @RequiredArgsConstructor @RequestMapping("/api/v1")
public class HistoricalSanctionController {
    private final HistoricalSanctionService service;
    public record Referral(@NotBlank String officerId,@NotBlank @Size(min=8,max=2000) String reason) {}
    public record Source(@NotBlank @Size(max=150) String reference,@NotNull LocalDate date,@NotBlank @Size(max=150) String authority,
                         @NotNull BigDecimal amount,@NotBlank @Size(min=8,max=2000) String remarks) {}

    @GetMapping("/admin/verification/historical-orders")
    public ApiResponse<PagedResponse<HistoricalSanctionService.Case>> list(@RequestParam(defaultValue="0") int page,@AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(PagedResponse.from(service.list(page,actor)));
    }
    @PostMapping("/admin/verification/historical-orders/{applicationId}/refer")
    public ApiResponse<UUID> refer(@PathVariable UUID applicationId,@Valid @RequestBody Referral body,@AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(service.refer(applicationId,body.officerId(),body.reason(),actor));
    }
    @PostMapping("/officer/workspace/tasks/{taskId}/historical-order")
    public ApiResponse<SanctionController.OrderView> record(@PathVariable UUID taskId,@Valid @RequestBody Source body,@AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(service.record(taskId,body,actor));
    }
}
