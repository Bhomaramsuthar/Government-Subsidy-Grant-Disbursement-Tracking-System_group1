package com.sgdts.sgdts.compliance;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class ComplianceScheduler {

    private final ComplianceService complianceService;
    private final ComplianceReminderService complianceReminderService;
    private final ComplianceReminderSettings settings;
    @lombok.Getter private volatile String lastOutcome = "NOT_RUN";

    @Scheduled(fixedDelayString = "${sgdts.compliance.interval-ms:3600000}")
    public void runComplianceJobs() {
        org.slf4j.MDC.put("correlationId", java.util.UUID.randomUUID().toString());
        boolean failed = false;
        try {
            try {
                int overdueCount = complianceService.checkAndProcessOverdue();
                if (overdueCount > 0) log.info("event=compliance_overdue outcome=SUCCESS processed={}", overdueCount);
            } catch (RuntimeException e) {
                failed = true;
                log.error("event=compliance_overdue outcome=FAILED errorType={}", e.getClass().getSimpleName());
            }
            try {
                int reminderCount = settings.enabled() ? complianceReminderService.processReminders() : 0;
                if (reminderCount > 0) log.info("event=compliance_reminders outcome=SUCCESS created={}", reminderCount);
            } catch (RuntimeException e) {
                failed = true;
                log.error("event=compliance_reminders outcome=FAILED errorType={}", e.getClass().getSimpleName());
            }
        } finally {
            lastOutcome = failed ? "FAILED" : "SUCCESS";
            org.slf4j.MDC.remove("correlationId");
        }
    }
}
