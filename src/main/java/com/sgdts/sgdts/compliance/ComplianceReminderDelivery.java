package com.sgdts.sgdts.compliance;

import java.util.Optional;
import java.util.UUID;

public interface ComplianceReminderDelivery {
    Optional<UUID> deliver(UUID applicationId, String reminderType, String message);
}
