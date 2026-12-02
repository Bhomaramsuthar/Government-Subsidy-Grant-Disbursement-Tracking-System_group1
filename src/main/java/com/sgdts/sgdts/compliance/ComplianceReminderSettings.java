package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Entity
@Table(name = "compliance_reminder_settings")
class ComplianceReminderSetting {
    @Id
    Integer id;
    boolean enabled;

    protected ComplianceReminderSetting() {}

    ComplianceReminderSetting(int id, boolean enabled) {
        this.id = id;
        this.enabled = enabled;
    }
}

interface ComplianceReminderSettingRepository extends JpaRepository<ComplianceReminderSetting, Integer> {}

@Service
@RequiredArgsConstructor
public class ComplianceReminderSettings {
    private final ComplianceReminderSettingRepository settings;
    private final ApplicationAccessService access;
    private final OperationalAuditService audit;

    @Transactional(readOnly = true)
    public boolean enabled() {
        return settings.findById(1).map(setting -> setting.enabled).orElse(true);
    }

    @Transactional
    public boolean update(boolean enabled, AccountPrincipal actor) {
        access.requireAdmin(actor);
        settings.save(new ComplianceReminderSetting(1, enabled));
        audit.record(actor, "COMPLIANCE_REMINDER_SETTINGS_UPDATED", "COMPLIANCE_REMINDER_SETTINGS",
                new java.util.UUID(0, 1), null, null, "SUCCESS", "enabled=" + enabled);
        return enabled;
    }
}
