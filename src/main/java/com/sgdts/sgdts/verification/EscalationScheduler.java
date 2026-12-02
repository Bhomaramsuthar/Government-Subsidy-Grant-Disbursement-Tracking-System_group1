package com.sgdts.sgdts.verification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Scheduled trigger for the escalation service.
 * Runs every hour. The core escalation logic lives in {@link EscalationService}
 * so it can be tested independently of this scheduler.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class EscalationScheduler {

    private final EscalationService escalationService;
    @lombok.Getter private volatile String lastOutcome = "NOT_RUN";

    /** Runs every hour (3 600 000 ms). Adjust via application properties if needed. */
    @Scheduled(fixedDelayString = "${sgdts.escalation.interval-ms:3600000}")
    public void runEscalation() {
        org.slf4j.MDC.put("correlationId", java.util.UUID.randomUUID().toString());
        boolean failed = false;
        try {
            try {
                escalationService.escalateOverdueTasks();
            } catch (RuntimeException e) {
                failed = true;
                log.error("event=verification_escalation outcome=FAILED errorType={}", e.getClass().getSimpleName());
            }
            try {
                int reminders = escalationService.notifyUpcomingDeadlines(java.time.LocalDateTime.now());
                if (reminders > 0) log.info("event=verification_deadline_reminder outcome=SUCCESS created={}", reminders);
            } catch (RuntimeException e) {
                failed = true;
                log.error("event=verification_deadline_reminder outcome=FAILED errorType={}", e.getClass().getSimpleName());
            }
        } finally {
            lastOutcome = failed ? "FAILED" : "SUCCESS";
            org.slf4j.MDC.remove("correlationId");
        }
    }
}
