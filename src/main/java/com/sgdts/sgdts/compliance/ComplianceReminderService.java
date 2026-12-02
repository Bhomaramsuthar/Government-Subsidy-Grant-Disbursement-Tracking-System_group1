package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.audit.OperationalAuditService;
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
    private final ComplianceReminderDelivery delivery;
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
            var recipient = delivery.deliver(requirement.getApplicationId(), entry.getReminderType(), entry.getMessage());
            if (recipient.isEmpty()) {
                audit.record(null, "REMINDER_INBOX_RETRY", "COMPLIANCE_REMINDER", entry.getId(),
                        requirement.getApplicationId(), null, "FAILED", "Beneficiary record is unavailable");
                continue;
            }
            entry.setDeliveryStatus("IN_APP_QUEUED");
            entry.setRecipient(recipient.get().toString());
            entry.setFailureReason(null);
            audit.record(null, "REMINDER_INBOX_RETRY", "COMPLIANCE_REMINDER", entry.getId(),
                    requirement.getApplicationId(), null, "SUCCESS", "Persistent inbox entry created");
        }
    }

    private int create(ComplianceRequirement req,String type,LocalDate scheduled){
        if(reminderLogs.existsByRequirementIdAndReminderTypeAndScheduledDate(req.getId(),type,scheduled))return 0;
        String message="Compliance requirement '"+(req.getTitle()==null?req.getDescription():req.getTitle())+"' "+(type.equals("OVERDUE")?"is overdue":"is due "+(type.equals("DUE_TODAY")?"today":"in "+type.substring(0,type.indexOf('_'))+" day(s)"))+" (due "+req.getDueDate()+").";
        var logEntry = reminderLogs.saveAndFlush(ComplianceReminderLog.builder()
                .requirementId(req.getId()).reminderType(type).scheduledDate(scheduled)
                .sentAt(LocalDateTime.now(clock)).message(message)
                .deliveryStatus("FAILED").deliveryAttemptCount(1)
                .lastDeliveryAttemptAt(LocalDateTime.now(clock)).build());
        var recipient = delivery.deliver(req.getApplicationId(), type, message);
        if (recipient.isPresent()) {
            logEntry.setRecipient(recipient.get().toString());
            logEntry.setDeliveryStatus("IN_APP_QUEUED");
        } else {
            logEntry.setFailureReason("Beneficiary record is unavailable");
        }
        audit.record(null,"COMPLIANCE_REMINDER_GENERATED","COMPLIANCE_REMINDER",logEntry.getId(),req.getApplicationId(),null,logEntry.getDeliveryStatus(),"requirement="+req.getId()+"; type="+type+"; dueDate="+req.getDueDate());
        if(recipient.isPresent())log.info("Created persistent in-app compliance reminder type={} requirement={}",type,req.getId());
        return 1;
    }
}
