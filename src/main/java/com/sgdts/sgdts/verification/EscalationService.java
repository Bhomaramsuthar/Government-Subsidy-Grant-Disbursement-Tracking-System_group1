package com.sgdts.sgdts.verification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.ArrayList;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * Escalation service for overdue verification tasks.
 *
 * <p>Design notes:
 * <ul>
 *   <li>The escalation decision logic is in {@code escalateOverdueTasks(LocalDateTime)} so it can be
 *       unit-tested without waiting for real time.</li>
 *   <li>Each task is escalated at most once per scheduler run to prevent duplicates.</li>
 *   <li>Terminal tasks (COMPLETED, CANCELLED) are never escalated.</li>
 *   <li>Maximum escalation level is {@link EscalationLevel#LEVEL_3}; tasks already at
 *       that level are not escalated again.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class EscalationService {
    public static final long DEADLINE_WARNING_HOURS = 24;

    private static final List<EscalationLevel> ESCALATABLE_LEVELS =
            List.of(EscalationLevel.NONE, EscalationLevel.LEVEL_1, EscalationLevel.LEVEL_2);

    private final VerificationTaskRepository taskRepository;
    private final Clock clock;
    @Autowired(required=false) private VerificationAuditRepository auditRepository;
    @Autowired(required=false) private OfficerNotificationRepository notificationRepository;
    @Autowired private OfficerProfileRepository profiles;
    @Autowired private com.sgdts.sgdts.audit.OperationalAuditService operationalAudit;
    @org.springframework.beans.factory.annotation.Value("${sgdts.escalation.follow-up-hours:24}")
    private long followUpHours = 24;

    /**
     * Finds all PENDING tasks whose due date has passed as of now and escalates them.
     */
    @Transactional
    public int escalateOverdueTasks() {
        return escalateOverdueTasks(LocalDateTime.now(clock));
    }

    /**
     * Finds all PENDING tasks whose due date has passed as of the specified cutoff time
     * and escalates them by one level. Completed and already-max-escalated tasks are skipped.
     *
     * @param asOf cutoff timestamp to test for overdue status
     * @return number of tasks escalated in this run
     */
    @Transactional
    public int escalateOverdueTasks(LocalDateTime asOf) {
        List<VerificationTask> overdueTasks = new ArrayList<>(
                taskRepository.findByStatusAndDueAtBefore(TaskStatus.PENDING, asOf));
        if (followUpHours > 0) {
            overdueTasks.addAll(taskRepository.findByStatusAndEscalationLevelInAndEscalatedAtBefore(
                    TaskStatus.ESCALATED, List.of(EscalationLevel.LEVEL_1, EscalationLevel.LEVEL_2),
                    asOf.minusHours(followUpHours)));
        }

        int escalated = 0;
        for (VerificationTask task : overdueTasks) {
            if (canEscalate(task)) {
                escalate(task, asOf);
                escalated++;
            }
        }

        if (escalated > 0) {
            log.info("Escalation run at {}: escalated {} task(s)", asOf, escalated);
        }
        return escalated;
    }

    @Transactional
    public int notifyUpcomingDeadlines(LocalDateTime asOf){
        if(notificationRepository==null)return 0;
        List<VerificationTask> dueSoon=taskRepository.findByStatusInAndDueAtBetween(List.of(TaskStatus.PENDING,TaskStatus.ESCALATED),asOf,asOf.plusHours(DEADLINE_WARNING_HOURS));int created=0;
        for (VerificationTask task : dueSoon) {
            String officer = task.getAssignedOfficerId();
            if (officer == null || notificationRepository.existsByTaskIdAndEventTypeAndOfficerIdIgnoreCase(
                    task.getId(), "DEADLINE_UPCOMING", officer)) continue;
            notificationRepository.save(OfficerNotification.builder().officerId(officer).eventType("DEADLINE_UPCOMING")
                    .message("An assigned verification task is due within 24 hours")
                    .applicationId(task.getApplicationId()).taskId(task.getId()).build());
            created++;
        }
        return created;
    }

    private boolean canEscalate(VerificationTask task) {
        return !task.isTerminal() && ESCALATABLE_LEVELS.contains(task.getEscalationLevel());
    }

    private void escalate(VerificationTask task, LocalDateTime asOf) {
        EscalationLevel previous = task.getEscalationLevel();
        EscalationLevel next = nextLevel(previous);

        task.setEscalationLevel(next);
        task.setStatus(TaskStatus.ESCALATED);
        if (task.getEscalatedAt() == null) task.setEscalationOriginalAssignee(task.getAssignedOfficerId());
        task.setEscalatedAt(asOf);
        task.setEscalationAcknowledgedAt(null);
        String assignee = task.getAssignedOfficerId();
        String supervisor = assignee == null || profiles == null ? null : profiles.findByOfficerIdIgnoreCase(assignee)
                .map(OfficerProfile::getSupervisorId).flatMap(profiles::findById)
                .filter(OfficerProfile::isActive).map(OfficerProfile::getOfficerId)
                .filter(id -> !id.equalsIgnoreCase(assignee)).orElse(null);
        task.setEscalatedTo(supervisor);

        String entry = next.name() + ":" + asOf + ":Overdue — escalated from " + previous.name();
        task.getEscalationHistory().add(entry);

        taskRepository.save(task);
        if(auditRepository!=null) auditRepository.save(VerificationAuditEvent.builder().taskId(task.getId()).applicationId(task.getApplicationId()).actorId("SYSTEM").actorRole("SYSTEM").action("SLA_OVERDUE_ESCALATED").resourceType("VERIFICATION_TASK").resourceId(task.getId()).reason("Task deadline passed at "+task.getDueAt()).outcome(next.name()).build());
        if(notificationRepository!=null&&task.getAssignedOfficerId()!=null)notificationRepository.save(OfficerNotification.builder().officerId(task.getAssignedOfficerId()).eventType("TASK_OVERDUE_ESCALATED").message("Your verification task is overdue and has been escalated").applicationId(task.getApplicationId()).taskId(task.getId()).build());
        if (notificationRepository != null && supervisor != null) {
            notificationRepository.save(OfficerNotification.builder().officerId(supervisor)
                    .eventType("SUPERVISOR_ESCALATION").message("An overdue task assigned to an officer you supervise was escalated.")
                    .applicationId(task.getApplicationId()).taskId(task.getId()).build());
        }
        if (operationalAudit != null) operationalAudit.record(null, "SLA_OVERDUE_ESCALATED", "VERIFICATION_TASK",
                task.getId(), task.getApplicationId(), "Task deadline passed", next.name(),
                "previousLevel=" + previous + "; assignee=" + assignee + "; supervisor=" + supervisor);
        log.debug("Task {} escalated {} → {}", task.getId(), previous, next);
    }

    @Transactional
    public void acknowledge(java.util.UUID id, com.sgdts.sgdts.security.AccountPrincipal actor) {
        if (actor == null || actor.officerId() == null || actor.role() == com.sgdts.sgdts.security.SgdtsRole.AUDITOR
                || actor.role() == com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY) {
            throw new org.springframework.security.access.AccessDeniedException("An assigned officer or supervisor is required");
        }
        var task = taskRepository.lockById(id)
                .orElseThrow(() -> new com.sgdts.sgdts.common.NotFoundException("Verification task", id));
        if (!actor.officerId().equalsIgnoreCase(task.getAssignedOfficerId())
                && !actor.officerId().equalsIgnoreCase(task.getEscalatedTo())) {
            throw new org.springframework.security.access.AccessDeniedException("Escalation is outside your assignment");
        }
        if (task.isTerminal() || task.getEscalationLevel() == EscalationLevel.NONE) {
            throw new com.sgdts.sgdts.common.BusinessException("There is no open escalation to acknowledge");
        }
        if (task.getEscalationAcknowledgedAt() == null) {
            task.setEscalationAcknowledgedAt(LocalDateTime.now(clock));
            operationalAudit.record(actor, "ESCALATION_ACKNOWLEDGED", "VERIFICATION_TASK",
                    id, task.getApplicationId(), null, "SUCCESS", "level=" + task.getEscalationLevel());
        }
    }

    private EscalationLevel nextLevel(EscalationLevel current) {
        return switch (current) {
            case NONE    -> EscalationLevel.LEVEL_1;
            case LEVEL_1 -> EscalationLevel.LEVEL_2;
            case LEVEL_2 -> EscalationLevel.LEVEL_3;
            default      -> EscalationLevel.LEVEL_3;
        };
    }
}
