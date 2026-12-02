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
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.common.BusinessException;
import org.springframework.security.access.AccessDeniedException;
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
    private final VerificationTaskRepository tasks;
    private final OfficerNotificationRepository officerNotifications;
    private final com.sgdts.sgdts.security.ApplicationAccessService access;
    @org.springframework.beans.factory.annotation.Autowired
    private com.sgdts.sgdts.verification.OfficerProfileRepository profiles;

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
        if (existing != null) {
            var previousSeverity = existing.getSeverity();
            existing.setDueDate(requirement.getDueDate());
            existing.setBeneficiaryId(requirement.getBeneficiaryId());
            existing.setDaysOverdue(daysOverdue);
            existing.setSeverity(severity);
            if (previousSeverity != severity) {
                audit.record(null, "NON_COMPLIANCE_SEVERITY_CHANGED", "NON_COMPLIANCE_FLAG",
                        existing.getId(), existing.getApplicationId(), null, "SUCCESS",
                        "from=" + previousSeverity + "; to=" + severity);
            }
            escalateCritical(existing);
            return existing;
        }
        NonComplianceFlag flag = NonComplianceFlag.builder()
                .applicationId(requirement.getApplicationId())
                .stageId(requirement.getStageId())
                .beneficiaryId(requirement.getBeneficiaryId())
                .dueDate(requirement.getDueDate())
                .daysOverdue(daysOverdue)
                .requirementId(requirement.getId())
                .flagType("OVERDUE_COMPLIANCE")
                .severity(severity)
                .reason("Requirement '" + requirement.getDescription() + "' is overdue by " + daysOverdue + " day(s)")
                .status(NonComplianceFlagStatus.OPEN)
                .createdAt(LocalDateTime.now(clock))
                .build();

        NonComplianceFlag saved = flagRepository.save(flag);
        notifyAssignedOfficers(requirement, saved);
        audit.record(null,"NON_COMPLIANCE_FLAG_CREATED","NON_COMPLIANCE_FLAG",saved.getId(),saved.getApplicationId(),saved.getReason(),"SUCCESS","severity="+saved.getSeverity());
        escalateCritical(saved);
        log.warn("Created NonComplianceFlag id={} requirementId={} severity={}", saved.getId(), requirement.getId(), severity);
        return saved;
    }

    private void notifyAssignedOfficers(ComplianceRequirement requirement, NonComplianceFlag flag) {
        assignedOfficers(requirement.getApplicationId())
                .forEach(task->officerNotifications.save(OfficerNotification.builder().officerId(task.getAssignedOfficerId()).eventType("COMPLIANCE_FLAG_CREATED")
                        .message("A mandatory compliance requirement requires attention.").applicationId(flag.getApplicationId()).taskId(task.getId()).build()));
    }

    private List<com.sgdts.sgdts.verification.VerificationTask> assignedOfficers(UUID applicationId) {
        var recipients = new java.util.LinkedHashMap<String, com.sgdts.sgdts.verification.VerificationTask>();
        tasks.findByApplicationId(applicationId).stream()
                .filter(task -> task.getAssignedOfficerId() != null && !task.getAssignedOfficerId().isBlank())
                .sorted(java.util.Comparator.comparing(com.sgdts.sgdts.verification.VerificationTask::getId))
                .forEach(task -> recipients.putIfAbsent(task.getAssignedOfficerId().toLowerCase(java.util.Locale.ROOT), task));
        return List.copyOf(recipients.values());
    }

    private void escalateCritical(NonComplianceFlag flag) {
        if (flag.getSeverity() != NonComplianceSeverity.CRITICAL || flag.getStatus() != NonComplianceFlagStatus.OPEN) return;
        flag.setStatus(NonComplianceFlagStatus.UNDER_REVIEW);
        notifyComplianceEscalation(flag);
        audit.record(null, "NON_COMPLIANCE_FLAG_ESCALATED", "NON_COMPLIANCE_FLAG", flag.getId(),
                flag.getApplicationId(), "Critical overdue compliance", "SUCCESS", null);
    }

    private void notifyComplianceEscalation(NonComplianceFlag flag) {
        var recipients = new java.util.HashSet<String>();
        for (var task : assignedOfficers(flag.getApplicationId())) {
            notifyComplianceEscalation(flag, task, task.getAssignedOfficerId(), recipients);
            if (profiles != null) profiles.findByOfficerIdIgnoreCase(task.getAssignedOfficerId())
                    .map(com.sgdts.sgdts.verification.OfficerProfile::getSupervisorId)
                    .flatMap(profiles::findById).filter(com.sgdts.sgdts.verification.OfficerProfile::isActive)
                    .ifPresent(profile -> notifyComplianceEscalation(flag, task, profile.getOfficerId(), recipients));
        }
    }

    private void notifyComplianceEscalation(NonComplianceFlag flag, com.sgdts.sgdts.verification.VerificationTask task,
                                            String officer, java.util.Set<String> recipients) {
        if (!recipients.add(officer.toLowerCase(java.util.Locale.ROOT))) return;
        officerNotifications.save(OfficerNotification.builder().officerId(officer).eventType("COMPLIANCE_FLAG_ESCALATED")
                .message("A mandatory compliance requirement was escalated for review.")
                .applicationId(flag.getApplicationId()).taskId(task.getId()).build());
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
        access.requireRead(flag.getApplicationId(), actor);
        if (flag.getStatus() == NonComplianceFlagStatus.RESOLVED) {
            throw new com.sgdts.sgdts.common.ConflictException("This flag has already been resolved");
        }
        ComplianceRequirement requirement=requirements.findById(flag.getRequirementId()).orElseThrow(()->new NotFoundException("ComplianceRequirement",flag.getRequirementId()));
        if(requirement.getStatus()!=ComplianceStatus.VERIFIED&&requirement.getStatus()!=ComplianceStatus.WAIVED)throw new BusinessException("Resolve the compliance requirement before closing its non-compliance flag");
        flag.setStatus(NonComplianceFlagStatus.RESOLVED);
        flag.setResolvedAt(LocalDateTime.now(clock));
        flag.setResolvedBy(actor.officerId() == null ? actor.email() : actor.officerId());
        flag.setResolutionDetails(reason.trim());
        NonComplianceFlag saved = flagRepository.save(flag);
        audit.record(actor,"NON_COMPLIANCE_FLAG_RESOLVED","NON_COMPLIANCE_FLAG",saved.getId(),saved.getApplicationId(),reason,"SUCCESS","requirementStatus="+requirement.getStatus());
        log.info("Resolved NonComplianceFlag id={} by {}", flagId, saved.getResolvedBy());
        return NonComplianceFlagResponse.from(saved);
    }

    public NonComplianceFlagResponse escalate(UUID id, String reason, AccountPrincipal actor) {
        if (actor == null || actor.role() == com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY
                || actor.role() == com.sgdts.sgdts.security.SgdtsRole.AUDITOR) {
            throw new AccessDeniedException("An authorized officer is required to escalate a compliance flag");
        }
        if (reason == null || reason.isBlank()) throw new BusinessException("An escalation reason is required");
        var flag = findFlag(id);
        access.requireRead(flag.getApplicationId(), actor);
        if (flag.getStatus() != NonComplianceFlagStatus.OPEN) {
            throw new com.sgdts.sgdts.common.ConflictException("Only an open flag can be escalated for review");
        }
        flag.setStatus(NonComplianceFlagStatus.UNDER_REVIEW);
        notifyComplianceEscalation(flag);
        audit.record(actor, "NON_COMPLIANCE_FLAG_ESCALATED", "NON_COMPLIANCE_FLAG", id,
                flag.getApplicationId(), reason, "SUCCESS", null);
        return NonComplianceFlagResponse.from(flag);
    }

    @Transactional(readOnly=true)
    public NonComplianceFlag findFlag(UUID flagId){return flagRepository.findById(flagId).orElseThrow(()->new NotFoundException("NonComplianceFlag",flagId));}

    public void resolveOpenFlagForRequirement(UUID requirementId,String reason,AccountPrincipal actor){
        flagRepository.findActiveFlags(requirementId,List.of(NonComplianceFlagStatus.OPEN,NonComplianceFlagStatus.UNDER_REVIEW))
                .forEach(flag->resolveFlag(flag.getId(),reason,actor));
    }
}
