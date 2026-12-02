package com.sgdts.sgdts.config;

import com.sgdts.sgdts.compliance.ComplianceScheduler;
import com.sgdts.sgdts.verification.EscalationScheduler;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

@Component("operationsSubsystemHealthIndicator")
@RequiredArgsConstructor
class OperationsHealthIndicator implements HealthIndicator {
    private final JdbcTemplate jdbc;
    private final ComplianceScheduler compliance;
    private final EscalationScheduler escalation;
    @Value("${sgdts.document-storage.supabase-url:}")
    private String externalStorage;

    @Override
    public Health health() {
        boolean notifications = available("select read_at, recipient_account_id from beneficiary_notifications where 1=0")
                && available("select read_at from officer_notifications where 1=0");
        boolean payments = available("select id, status, attempt_count from payment_jobs where 1=0");
        boolean documentStore = available("select id, storage_key from application_documents where 1=0");
        String complianceStatus = compliance.getLastOutcome();
        String escalationStatus = escalation.getLastOutcome();
        boolean down = !notifications || !payments || !documentStore
                || "FAILED".equals(complianceStatus) || "FAILED".equals(escalationStatus);
        return (down ? Health.down() : Health.up())
                .withDetail("notificationStore", notifications ? "UP" : "DOWN")
                .withDetail("paymentStore", payments ? "UP" : "DOWN")
                .withDetail("documentStore", documentStore ? "UP" : "DOWN")
                .withDetail("externalStorageProbe", externalStorage.isBlank() ? "NOT_CONFIGURED" : "NOT_RUN")
                .withDetail("complianceScheduler", complianceStatus)
                .withDetail("escalationScheduler", escalationStatus)
                .build();
    }

    private boolean available(String sql) {
        try {
            jdbc.query(sql, rs -> {});
            return true;
        } catch (DataAccessException ex) {
            return false;
        }
    }
}
