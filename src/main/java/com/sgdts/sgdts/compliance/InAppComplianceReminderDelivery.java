package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.beneficiary.BeneficiaryRepository;
import com.sgdts.sgdts.notification.BeneficiaryNotification;
import com.sgdts.sgdts.notification.BeneficiaryNotificationRepository;
import com.sgdts.sgdts.notification.NotificationStatus;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.UUID;

@Component
@RequiredArgsConstructor
class InAppComplianceReminderDelivery implements ComplianceReminderDelivery {
    private final ApplicationRepository applications;
    private final BeneficiaryRepository beneficiaries;
    private final BeneficiaryNotificationRepository notifications;

    @Override
    public Optional<UUID> deliver(UUID applicationId, String reminderType, String message) {
        return applications.findById(applicationId)
                .flatMap(application -> beneficiaries.findById(application.getBeneficiaryId()))
                .map(beneficiary -> {
                    notifications.save(BeneficiaryNotification.builder()
                            .applicationId(applicationId)
                            .beneficiaryId(beneficiary.getId())
                            .recipientPhone(beneficiary.getPhone())
                            .templateCode("COMPLIANCE_" + reminderType)
                            .messageBody(message)
                            .status(NotificationStatus.QUEUED)
                            .build());
                    return beneficiary.getId();
                });
    }
}
