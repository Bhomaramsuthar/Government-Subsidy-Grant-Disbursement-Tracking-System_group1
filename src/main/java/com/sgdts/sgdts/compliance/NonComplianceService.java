package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.compliance.dto.NonComplianceFlagResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.time.Clock;
import java.time.LocalDateTime;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.common.BusinessException;
import org.springframework.security.access.AccessDeniedException;
import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.beneficiary.BeneficiaryRepository;
import com.sgdts.sgdts.notification.BeneficiaryNotification;
import com.sgdts.sgdts.notification.BeneficiaryNotificationRepository;
import com.sgdts.sgdts.notification.NotificationStatus;
import com.sgdts.sgdts.verification.VerificationTaskRepository;
import com.sgdts.sgdts.verification.OfficerNotification;
import com.sgdts.sgdts.verification.OfficerNotificationRepository;

@Service
@RequiredArgsConstructor
@Slf4j
@Transactional
public class NonComplianceService {

    private final NonComplianceFlagRepository flagRepository;
    private final ComplianceRequirementRepository requirements;
    private final OperationalAuditService audit;
    private final Clock clock;
    private final ApplicationRepository applications;
    private final BeneficiaryRepository beneficiaries;
    private final BeneficiaryNotificationRepository notifications;
    private final VerificationTaskRepository tasks;
    private final OfficerNotificationRepository officerNotifications;

    public NonComplianceFlag createFlagForOverdue(ComplianceRequirement requirement, long daysOverdue) {
        NonComplianceSeverity severity;
        if (daysOverdue < 7) {
            severity = NonComplianceSeverity.LOW;
        } else if (daysOverdue < 14) {
            severity = NonComplianceSeverity.MEDIUM;
        } else if (daysOverdue < 30) {
            severity = NonComplianceSeverity.HIGH;
        } else {
            severity = NonComplianceSeverity.CRITICAL;
        }

        NonComplianceFlag existing=flagRepository.findActiveFlags(requirement.getId(),List.of(NonComplianceFlagStatus.OPEN,NonComplianceFlagStatus.UNDER_REVIEW)).stream().findFirst().orElse(null);
        if(existing!=null){if(existing.getSeverity()!=severity){NonComplianceSeverity before=existing.getSeverity();existing.setSeverity(severity);existing.setReason("Requirement '"+requirement.getDescription()+"' is overdue by "+daysOverdue+" day(s)");existing=flagRepository.save(existing);audit.record(null,"NON_COMPLIANCE_SEVERITY_CHANGED","NON_COMPLIANCE_FLAG",existing.getId(),existing.getApplicationId(),null,"SUCCESS","from="+before+"; to="+severity);}return existing;}
        NonComplianceFlag flag = NonComplianceFlag.builder()
                .applicationId(requirement.getApplicationId())
                .stageId(requirement.getStageId())
                .requirementId(requirement.getId())
                .flagType("OVERDUE_COMPLIANCE")
                .severity(severity)
                .reason("Requirement '" + requirement.getDescription() + "' is overdue by " + daysOverdue + " day(s)")
                .status(NonComplianceFlagStatus.OPEN)
                .createdAt(LocalDateTime.now(clock))
                .build();

        NonComplianceFlag saved = flagRepository.save(flag);
        notifyResponsibleParties(requirement,saved);
        audit.record(null,"NON_COMPLIANCE_FLAG_CREATED","NON_COMPLIANCE_FLAG",saved.getId(),saved.getApplicationId(),saved.getReason(),"SUCCESS","severity="+saved.getSeverity());
        log.warn("Created NonComplianceFlag id={} requirementId={} severity={}", saved.getId(), requirement.getId(), severity);
        return saved;
    }

    private void notifyResponsibleParties(ComplianceRequirement requirement,NonComplianceFlag flag){
        applications.findById(requirement.getApplicationId()).ifPresent(app->{
            beneficiaries.findById(app.getBeneficiaryId()).ifPresent(beneficiary->notifications.save(BeneficiaryNotification.builder()
                    .applicationId(app.getId()).beneficiaryId(beneficiary.getId()).recipientPhone(beneficiary.getPhone())
                    .templateCode("COMPLIANCE_OVERDUE").messageBody("A mandatory compliance requirement is overdue. Please review your application and submit the requested evidence.")
                    .status(NotificationStatus.QUEUED).build()));
        });
        tasks.findByApplicationId(requirement.getApplicationId()).stream().filter(t->t.getAssignedOfficerId()!=null&&!t.getAssignedOfficerId().isBlank())
                .forEach(task->officerNotifications.save(OfficerNotification.builder().officerId(task.getAssignedOfficerId()).eventType("COMPLIANCE_FLAG_CREATED")
                        .message("A mandatory compliance requirement requires attention.").applicationId(flag.getApplicationId()).taskId(task.getId()).build()));
    }

    @Transactional(readOnly = true)
    public List<NonComplianceFlagResponse> listByApplication(UUID applicationId) {
        return flagRepository.findByApplicationId(applicationId).stream()
                .map(NonComplianceFlagResponse::from)
                .toList();
    }

    public NonComplianceFlagResponse resolveFlag(UUID flagId,String reason,AccountPrincipal actor) {
        if(actor==null||actor.role()==com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY||actor.role()==com.sgdts.sgdts.security.SgdtsRole.AUDITOR)throw new AccessDeniedException("An authorized officer is required to resolve a compliance flag");
        if(reason==null||reason.isBlank())throw new BusinessException("A resolution reason is required");
        NonComplianceFlag flag = flagRepository.findById(flagId)
                .orElseThrow(() -> new NotFoundException("NonComplianceFlag", flagId));
        ComplianceRequirement requirement=requirements.findById(flag.getRequirementId()).orElseThrow(()->new NotFoundException("ComplianceRequirement",flag.getRequirementId()));
        if(requirement.getStatus()!=ComplianceStatus.VERIFIED&&requirement.getStatus()!=ComplianceStatus.WAIVED)throw new BusinessException("Resolve the compliance requirement before closing its non-compliance flag");
        flag.setStatus(NonComplianceFlagStatus.RESOLVED);
        flag.setResolvedAt(LocalDateTime.now(clock));
        flag.setResolvedBy(actor.officerId()==null?actor.email():actor.officerId());flag.setReason((flag.getReason()==null?"":flag.getReason()+" | ")+"Resolution: "+reason.trim());
        NonComplianceFlag saved = flagRepository.save(flag);
        audit.record(actor,"NON_COMPLIANCE_FLAG_RESOLVED","NON_COMPLIANCE_FLAG",saved.getId(),saved.getApplicationId(),reason,"SUCCESS","requirementStatus="+requirement.getStatus());
        log.info("Resolved NonComplianceFlag id={} by {}", flagId, saved.getResolvedBy());
        return NonComplianceFlagResponse.from(saved);
    }

    @Transactional(readOnly=true)
    public NonComplianceFlag findFlag(UUID flagId){return flagRepository.findById(flagId).orElseThrow(()->new NotFoundException("NonComplianceFlag",flagId));}

    public void resolveOpenFlagForRequirement(UUID requirementId,String reason,AccountPrincipal actor){
        flagRepository.findActiveFlags(requirementId,List.of(NonComplianceFlagStatus.OPEN,NonComplianceFlagStatus.UNDER_REVIEW))
                .forEach(flag->resolveFlag(flag.getId(),reason,actor));
    }
}
