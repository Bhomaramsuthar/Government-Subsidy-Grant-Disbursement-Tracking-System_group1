package com.sgdts.sgdts.disbursement;

import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.security.AccountPrincipal;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class PaymentAudit {
    private final OperationalAuditService audit;

    static AccountPrincipal principal() {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        return auth != null && auth.getPrincipal() instanceof AccountPrincipal actor ? actor : null;
    }

    static String actorId() {
        var actor = principal();
        return actor == null ? "SYSTEM" : actor.officerId() == null ? actor.email() : actor.officerId();
    }

    public void record(String action, String type, UUID id, UUID applicationId, String detail) {
        audit.record(principal(), action, type, id, applicationId, null, "SUCCESS", detail);
    }

    public void failure(String action, String type, UUID id, UUID applicationId, String reason) {
        audit.record(principal(), action, type, id, applicationId, reason, "FAILED", null);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void rejected(String action, String type, UUID id, String reason) {
        audit.record(principal(), action, type, id, null, reason, "REJECTED", null);
    }
}
