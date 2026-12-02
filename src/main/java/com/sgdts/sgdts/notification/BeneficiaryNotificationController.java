package com.sgdts.sgdts.notification;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import com.sgdts.sgdts.security.SgdtsRole;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
public class BeneficiaryNotificationController {
    private final BeneficiaryNotificationService service;
    private final ApplicationAccessService access;

    @GetMapping
    public ApiResponse<List<Notice>> list(@RequestParam(required = false) UUID applicationId,
                                         @AuthenticationPrincipal AccountPrincipal actor) {
        UUID beneficiaryId = requireBeneficiary(actor);
        if (applicationId != null) access.requireRead(applicationId, actor);
        return ApiResponse.success(service.listForBeneficiary(beneficiaryId, applicationId).stream()
                .map(Notice::from).toList());
    }

    @GetMapping("/{id}")
    public ApiResponse<Notice> get(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        UUID beneficiaryId = requireBeneficiary(actor);
        var notice = service.get(id);
        if (!beneficiaryId.equals(notice.getBeneficiaryId())) {
            throw new AccessDeniedException("Notification belongs to another beneficiary");
        }
        return ApiResponse.success(Notice.from(notice));
    }

    @PatchMapping("/{id}/read")
    public ApiResponse<Notice> read(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(Notice.from(service.markRead(id, requireBeneficiary(actor))));
    }

    private UUID requireBeneficiary(AccountPrincipal actor) {
        if (actor == null || actor.role() != SgdtsRole.BENEFICIARY || actor.beneficiaryId() == null) {
            throw new AccessDeniedException("Only a beneficiary can access beneficiary notifications");
        }
        return actor.beneficiaryId();
    }

    public record Notice(UUID id, UUID applicationId, String templateCode, String messageBody,
                         NotificationStatus status, LocalDateTime createdAt, LocalDateTime readAt) {
        static Notice from(BeneficiaryNotification n) {
            String message = switch (n.getTemplateCode()) {
                case "RETURN_FOR_CLARIFICATION", "REQUEST_ADDITIONAL_DOCUMENTS" ->
                    "Your application requires a response. Open the tracker to review available requests.";
                default -> n.getMessageBody();
            };
            return new Notice(n.getId(), n.getApplicationId(), n.getTemplateCode(), message,
                    n.getStatus(), n.getCreatedAt(), n.getReadAt());
        }
    }
}
