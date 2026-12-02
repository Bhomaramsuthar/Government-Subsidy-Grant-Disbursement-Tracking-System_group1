package com.sgdts.sgdts.audit;

import com.sgdts.sgdts.security.AccountPrincipal;
import lombok.RequiredArgsConstructor;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class OperationalAuditService {
    private final OperationalAuditRepository repository;
    @org.springframework.beans.factory.annotation.Autowired
    private org.springframework.context.ApplicationEventPublisher events;

    public OperationalAuditEvent record(AccountPrincipal actor, String action, String type, UUID resource,
                                         UUID applicationId, String reason, String outcome, String details) {
        String actorId = actor == null ? "SYSTEM"
                : actor.officerId() != null ? actor.officerId()
                : actor.beneficiaryId() != null ? actor.beneficiaryId().toString()
                : actor.email();
        String role = actor == null ? "SYSTEM" : actor.role().name();
        String correlationId = StringUtils.hasText(MDC.get("correlationId"))
                ? MDC.get("correlationId") : UUID.randomUUID().toString();
        var event = repository.save(OperationalAuditEvent.builder()
                .actorId(actorId)
                .actorRole(role)
                .action(action)
                .resourceType(type)
                .resourceId(resource)
                .applicationId(applicationId)
                .correlationId(correlationId)
                .reason(redact(reason))
                .outcome(outcome)
                .safeDetails(redact(details))
                .build());
        if (events != null) events.publishEvent(event);
        return event;
    }

    private String redact(String value) {
        if (value == null) return null;
        String safe = value.replaceAll("(?i)bearer\\s+[A-Za-z0-9._~+/-]+=*", "Bearer [REDACTED]")
                .replaceAll("(?i)(password|access[_ -]?token|refresh[_ -]?token|api[_ -]?key|secret)\\s*[:=].*", "$1=[REDACTED]")
                .replaceAll("(?<!\\d)(?:\\d[ -]?){12}(?!\\d)", "[REDACTED_ID]");
        return safe.length() > 2000 ? safe.substring(0, 2000) : safe;
    }
}
