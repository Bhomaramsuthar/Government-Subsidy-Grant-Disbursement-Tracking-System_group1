package com.sgdts.sgdts.verification;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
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

    private static final List<EscalationLevel> ESCALATABLE_LEVELS =
            List.of(EscalationLevel.NONE, EscalationLevel.LEVEL_1, EscalationLevel.LEVEL_2);

    private final VerificationTaskRepository taskRepository;
    private final Clock clock;
    @Autowired(required=false) private VerificationAuditRepository auditRepository;
    @Autowired(required=false) private OfficerNotificationRepository notificationRepository;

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
        List<VerificationTask> overdueTasks =
                taskRepository.findByStatusAndDueAtBefore(TaskStatus.PENDING, asOf);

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
        List<VerificationTask> dueSoon=taskRepository.findByStatusInAndDueAtBetween(List.of(TaskStatus.PENDING,TaskStatus.ESCALATED),asOf,asOf.plusHours(24));int created=0;
        for(VerificationTask task:dueSoon)if(task.getAssignedOfficerId()!=null&&!notificationRepository.existsByTaskIdAndEventType(task.getId(),"DEADLINE_UPCOMING")){notificationRepository.save(OfficerNotification.builder().officerId(task.getAssignedOfficerId()).eventType("DEADLINE_UPCOMING").message("An assigned verification task is due within 24 hours").applicationId(task.getApplicationId()).taskId(task.getId()).build());created++;}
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

        String entry = next.name() + ":" + asOf + ":Overdue — escalated from " + previous.name();
        task.getEscalationHistory().add(entry);

        taskRepository.save(task);
        if(auditRepository!=null) auditRepository.save(VerificationAuditEvent.builder().taskId(task.getId()).applicationId(task.getApplicationId()).actorId("SYSTEM").actorRole("SYSTEM").action("SLA_OVERDUE_ESCALATED").resourceType("VERIFICATION_TASK").resourceId(task.getId()).reason("Task deadline passed at "+task.getDueAt()).outcome(next.name()).build());
        if(notificationRepository!=null&&task.getAssignedOfficerId()!=null)notificationRepository.save(OfficerNotification.builder().officerId(task.getAssignedOfficerId()).eventType("TASK_OVERDUE_ESCALATED").message("Your verification task is overdue and has been escalated").applicationId(task.getApplicationId()).taskId(task.getId()).build());
        log.debug("Task {} escalated {} → {}", task.getId(), previous, next);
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
