package com.sgdts.sgdts.notification;

import com.sgdts.sgdts.audit.OperationalAuditEvent;
import com.sgdts.sgdts.security.SgdtsRole;
import com.sgdts.sgdts.security.UserAccountRepository;
import com.sgdts.sgdts.verification.VerificationStage;
import com.sgdts.sgdts.verification.VerificationTaskRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class OperationalNoticeListener {
    private static final Set<String> ACCOUNT_ACTIONS = Set.of("USER_ACTIVATED", "USER_REACTIVATED",
            "USER_SUSPENDED", "USER_ROLE_CHANGED", "OFFICER_JURISDICTION_CHANGED",
            "OFFICER_JURISDICTION_ASSIGNED", "OFFICER_JURISDICTION_ENDED");
    private final BeneficiaryNotificationRepository inbox;
    private final VerificationTaskRepository tasks;
    private final UserAccountRepository accounts;

    @EventListener
    public void route(OperationalAuditEvent event) {
        String message = switch (event.getAction()) {
            case "USER_ACTIVATED", "USER_REACTIVATED" -> "Your account was activated.";
            case "USER_SUSPENDED" -> "Your account was suspended.";
            case "USER_ROLE_CHANGED" -> "Your account role changed.";
            case "OFFICER_JURISDICTION_CHANGED", "OFFICER_JURISDICTION_ASSIGNED",
                 "OFFICER_JURISDICTION_ENDED" -> "Your jurisdiction assignments changed.";
            case "APPLICATION_SUBMITTED" -> "An application was submitted. Review the assignment backlog.";
            case "BATCH_CREATED" -> "A payment batch was created.";
            case "BATCH_PROCESSING_STARTED" -> "A payment batch entered processing.";
            case "PAYMENT_FAILED" -> "A payment attempt failed. Review the payment job in your finance workspace.";
            case "PAYMENT_SUCCESS" -> "A payment job completed successfully.";
            case "PAYMENT_RETRY" -> "A failed payment job was retried.";
            case "STAGE_READY" -> "A disbursement stage is ready for payment.";
            case "PLAN_CREATED" -> "A disbursement plan was created.";
            case "SANCTION_APPROVE" -> "A sanction order is ready for financial validation.";
            case "FINANCIAL_VALIDATION" -> "Financial validation is complete.";
            default -> null;
        };
        if (message == null) return;
        if (ACCOUNT_ACTIONS.contains(event.getAction())) {
            if ("USER_ACCOUNT".equals(event.getResourceType())) persist(event, event.getResourceId(), message);
            return;
        }
        if ("APPLICATION_SUBMITTED".equals(event.getAction())) {
            accounts.findByRoleAndActiveTrueOrderById(SgdtsRole.ADMINISTRATOR)
                    .forEach(account -> persist(event, account.getId(), message));
            return;
        }
        if ("PAYMENT_BATCH".equals(event.getResourceType())) {
            if (SgdtsRole.FINANCE_OFFICER.name().equals(event.getActorRole())) {
                accounts.findByOfficerIdIgnoreCase(event.getActorId())
                        .filter(account -> account.isActive() && account.getRole() == SgdtsRole.FINANCE_OFFICER)
                        .ifPresent(account -> persist(event, account.getId(), message));
            }
            return;
        }
        if (event.getApplicationId() == null) return;
        tasks.findByApplicationId(event.getApplicationId()).stream()
                .filter(task -> task.getStage() == VerificationStage.FINANCE_REVIEW)
                .map(task -> task.getAssignedOfficerId()).filter(java.util.Objects::nonNull).distinct()
                .forEach(officer -> accounts.findByOfficerIdIgnoreCase(officer)
                        .filter(account -> account.isActive() && account.getRole() == SgdtsRole.FINANCE_OFFICER)
                        .ifPresent(account -> persist(event, account.getId(), message)));
    }

    private void persist(OperationalAuditEvent event, UUID recipient, String message) {
        String key = event.getId() + ":" + recipient;
        if (inbox.existsByEventKey(key)) return;
        inbox.save(BeneficiaryNotification.builder()
                .applicationId(event.getApplicationId()).recipientAccountId(recipient)
                .resourceId(event.getResourceId()).resourceType(event.getResourceType())
                .eventKey(key).templateCode(event.getAction()).messageBody(message).build());
    }
}
