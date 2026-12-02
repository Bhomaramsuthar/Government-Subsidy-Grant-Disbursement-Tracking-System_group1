package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.beneficiary.BeneficiaryRepository;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.notification.*;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service @RequiredArgsConstructor @Slf4j @Transactional
public class ComplianceReminderService {
    private final ComplianceRequirementRepository requirements;
    private final ComplianceReminderLogRepository reminderLogs;
    private final ApplicationRepository applications;
    private final BeneficiaryRepository beneficiaries;
    private final BeneficiaryNotificationRepository notifications;
    private final OperationalAuditService audit;
    private final Clock clock;

    /** Idempotent by requirement/type/effective scheduled date; DB uniqueness covers concurrent replicas. */
    public synchronized int processReminders(){
        retryFailedInboxDeliveries();
        LocalDate today=LocalDate.now(clock);int created=0;
        for(int days:new int[]{7,3,1,0}){LocalDate due=today.plusDays(days);for(ComplianceRequirement r:requirements.findByDueDateAndStatusNotIn(due,List.of(ComplianceStatus.VERIFIED,ComplianceStatus.WAIVED)))created+=create(r,days==0?"DUE_TODAY":days+"_DAYS_BEFORE",due);}
        for(ComplianceRequirement r:requirements.findByDueDateLessThanAndStatusNotIn(today,List.of(ComplianceStatus.VERIFIED,ComplianceStatus.WAIVED)))created+=create(r,"OVERDUE",r.getDueDate().plusDays(1));
        return created;
    }
    private void retryFailedInboxDeliveries() {
        for (var entry : reminderLogs.findTop100ByDeliveryStatusOrderByLastDeliveryAttemptAtAsc("FAILED")) {
            var requirement = requirements.findById(entry.getRequirementId()).orElse(null);
            if (requirement == null || requirement.getStatus() == ComplianceStatus.VERIFIED
                    || requirement.getStatus() == ComplianceStatus.WAIVED) {
                entry.setDeliveryStatus("CANCELLED");
                continue;
            }
            entry.setDeliveryAttemptCount(entry.getDeliveryAttemptCount() + 1);
            entry.setLastDeliveryAttemptAt(LocalDateTime.now(clock));
            var recipient = applications.findById(requirement.getApplicationId())
                    .flatMap(app -> beneficiaries.findById(app.getBeneficiaryId()));
            if (recipient.isEmpty()) continue;
            var beneficiary = recipient.get();
            notifications.save(BeneficiaryNotification.builder()
                    .applicationId(requirement.getApplicationId()).beneficiaryId(beneficiary.getId())
                    .recipientPhone(beneficiary.getPhone()).templateCode("COMPLIANCE_" + entry.getReminderType())
                    .messageBody(entry.getMessage()).status(NotificationStatus.QUEUED).build());
            entry.setDeliveryStatus("IN_APP_QUEUED");
            entry.setRecipient(beneficiary.getId().toString());
            entry.setFailureReason(null);
            audit.record(null, "REMINDER_INBOX_RETRY", "COMPLIANCE_REMINDER", entry.getId(),
                    requirement.getApplicationId(), null, "SUCCESS", "Persistent inbox entry created");
        }
    }

    private int create(ComplianceRequirement req,String type,LocalDate scheduled){
        if(reminderLogs.existsByRequirementIdAndReminderTypeAndScheduledDate(req.getId(),type,scheduled))return 0;
        String message="Compliance requirement '"+(req.getTitle()==null?req.getDescription():req.getTitle())+"' "+(type.equals("OVERDUE")?"is overdue":"is due "+(type.equals("DUE_TODAY")?"today":"in "+type.substring(0,type.indexOf('_'))+" day(s)"))+" (due "+req.getDueDate()+").";
        var app=applications.findById(req.getApplicationId()).orElse(null);var beneficiary=app==null?null:beneficiaries.findById(app.getBeneficiaryId()).orElse(null);
        ComplianceReminderLog logEntry=reminderLogs.saveAndFlush(ComplianceReminderLog.builder().requirementId(req.getId()).reminderType(type).scheduledDate(scheduled).sentAt(LocalDateTime.now(clock)).message(message).recipient(beneficiary==null?null:beneficiary.getId().toString()).deliveryStatus(beneficiary==null?"FAILED":"IN_APP_QUEUED").deliveryAttemptCount(beneficiary==null?1:0).lastDeliveryAttemptAt(beneficiary==null?LocalDateTime.now(clock):null).failureReason(beneficiary==null?"Beneficiary record is unavailable":null).build());
        if(beneficiary!=null){notifications.save(BeneficiaryNotification.builder().applicationId(req.getApplicationId()).beneficiaryId(beneficiary.getId()).recipientPhone(beneficiary.getPhone()).templateCode("COMPLIANCE_"+type).messageBody(message).status(NotificationStatus.QUEUED).build());}
        audit.record(null,"COMPLIANCE_REMINDER_GENERATED","COMPLIANCE_REMINDER",logEntry.getId(),req.getApplicationId(),null,logEntry.getDeliveryStatus(),"requirement="+req.getId()+"; type="+type+"; dueDate="+req.getDueDate());
        if(beneficiary!=null)log.info("Created persistent in-app compliance reminder type={} requirement={}",type,req.getId());
        return 1;
    }
}
