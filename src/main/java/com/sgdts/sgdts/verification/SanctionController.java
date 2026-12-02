package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.security.AccountPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@RestController @RequiredArgsConstructor
@RequestMapping("/api/v1/officer/workspace/tasks/{taskId}")
public class SanctionController {
    private final SanctionService service;

    public enum Action { APPROVE, REJECT, RETURN_FOR_CLARIFICATION, REQUEST_ADDITIONAL_DOCUMENTS, REQUEST_ADDITIONAL_VERIFICATION, ESCALATE }
    public record Determination(@NotNull Action decision, BigDecimal amount, @NotBlank @Size(min=8,max=2000) String reason,
            @Size(max = 2000) String beneficiaryInstructions) {
        public Determination(Action decision, BigDecimal amount, String reason) {
            this(decision, amount, reason, null);
        }
    }
    public record OrderView(UUID id, String orderReference, String applicationReference, String beneficiaryName,
            String schemeName, BigDecimal sanctionedAmount, String sanctionedBy, LocalDateTime sanctionedAt,
            String remarks, String decision, String resultingStatus, String financeStatus, String validatedBy, LocalDateTime validatedAt, String recordedBy, LocalDateTime recordedAt, boolean existingPlan) {
        static OrderView from(SanctionOrder order) {
            return new OrderView(order.getId(),order.getOrderReference(),order.getApplicationReference(),order.getBeneficiaryName(),
                    order.getSchemeName(),order.getSanctionedAmount(),order.getSanctionedBy(),order.getSanctionedAt(),
                    order.getRemarks(),order.getDecision(),order.getResultingStatus(),order.getValidatedAt()==null ?
                    "AWAITING_VALIDATION" : (order.isExistingPlan() ? "EXISTING_PLAN_RECONCILED" : "READY_FOR_DISBURSEMENT"),order.getValidatedBy(),order.getValidatedAt(),order.getRecordedBy(),order.getRecordedAt(),order.isExistingPlan());
        }
    }
    @GetMapping("/sanction-order")
    public ApiResponse<OrderView> order(@PathVariable UUID taskId,@AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(service.review(taskId,actor));
    }
    @PostMapping("/sanction-decisions")
    public ApiResponse<String> decide(@PathVariable UUID taskId,@Valid @RequestBody Determination body,@AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success("Sanction decision recorded",service.decide(taskId,body,actor));
    }
    @PostMapping("/financial-validation")
    public ApiResponse<OrderView> validate(@PathVariable UUID taskId,@AuthenticationPrincipal AccountPrincipal actor,
            @RequestBody(required=false) java.util.Map<String,Object> body) {
        if(body!=null && !body.isEmpty()) throw new com.sgdts.sgdts.common.BusinessException("Financial validation accepts no changes to the sanction order");
        return ApiResponse.success(service.validate(taskId,actor));
    }
}
