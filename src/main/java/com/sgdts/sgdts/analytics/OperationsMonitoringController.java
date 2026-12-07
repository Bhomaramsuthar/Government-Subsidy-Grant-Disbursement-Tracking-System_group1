package com.sgdts.sgdts.analytics;

import com.sgdts.sgdts.analytics.dto.AnalyticsFilter;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.PagedResponse;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.SgdtsRole;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1/operations")
@RequiredArgsConstructor
public class OperationsMonitoringController {
    private static final String CASES = " from grant_application a join beneficiaries b on b.id=a.beneficiary_id ";
    private static final String TASKS = CASES + " join verification_tasks t on t.application_id=a.id ";
    private static final String ACTIVE = " and t.status in ('PENDING','ESCALATED')";
    private static final String SLA = """
            case when t.due_at < :now and t.escalation_level='LEVEL_3' then 'CRITICAL'
                 when t.due_at < :now then 'OVERDUE'
                 when t.due_at <= :soon then 'DUE_SOON'
                 else 'ON_TRACK' end
            """;
    private final AnalyticsService analytics;
    private final NamedParameterJdbcTemplate jdbc;
    private final Clock clock;
    private final com.sgdts.sgdts.verification.EscalationService escalationService;
    @Value("${sgdts.admin.overload-threshold:20}")
    private int overloadThreshold;

    @PatchMapping("/tasks/{id}/acknowledge")
    public ApiResponse<Void> acknowledge(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        escalationService.acknowledge(id, actor);
        return ApiResponse.success(null);
    }

    @GetMapping
    public ApiResponse<Map<String, Map<String, Long>>> summary(
            @AuthenticationPrincipal AccountPrincipal actor, @jakarta.validation.Valid @ModelAttribute AnalyticsFilter filter) {
        var scope = scope(actor, filter);
        var taskScope = taskScope(actor, scope, false);
        var result = new LinkedHashMap<String, Map<String, Long>>();
        boolean oversight = actor.role() == SgdtsRole.ADMINISTRATOR || actor.role() == SgdtsRole.AUDITOR;
        if (oversight || actor.role() == SgdtsRole.DISTRICT_OFFICER) {
            result.put("Applications", group("""
                    case when p.plan_status='COMPLETED' then 'COMPLETED'
                         when p.plan_status is not null and p.plan_status<>'CANCELLED' then 'DISBURSEMENT_PENDING'
                         else coalesce(a.current_verification_stage,cast(a.status as varchar(80))) end
                    """, CASES + " left join disbursement_plans p on p.application_id=a.id ", scope, " and a.status<>'DRAFT'"));
            result.put("Compliance", group("c.status",
                    CASES + " join compliance_requirements c on c.application_id=a.id ", scope, ""));
            result.put("Open compliance flags", group("f.severity",
                    CASES + " join non_compliance_flags f on f.application_id=a.id ", scope, " and f.status<>'RESOLVED'"));
        }
        result.put("Active tasks by stage", group("t.stage", TASKS, taskScope, ACTIVE));
        result.put("Verification SLA", group(SLA, TASKS, taskScope, ACTIVE + " and t.due_at is not null"));
        long unassigned = count(TASKS, taskScope, ACTIVE + " and t.assigned_officer_id is null");
        result.put("Assignment backlog", Map.of("UNASSIGNED", unassigned));
        Long averageMinutes = jdbc.queryForObject("""
                select cast(avg((extract(epoch from t.completed_at)-extract(epoch from t.created_at))/60) as bigint)
                """ + TASKS + taskScope.where() + " and t.status='COMPLETED' and t.completed_at>=t.created_at",
                taskScope.parameters(), Long.class);
        if (averageMinutes != null) result.put("Completed task processing", Map.of("AVERAGE_MINUTES", averageMinutes));
        if (oversight) {
            result.put("Officer availability", group("case when p.active then cast(p.availability as varchar(80)) else 'INACTIVE' end",
                    " from officer_profiles p ", new AnalyticsRepository.Scope(" where 1=1", scope.parameters()), ""));
            var params = new LinkedHashMap<>(taskScope.parameters());
            params.put("overload", overloadThreshold);
            long overloaded = jdbc.queryForObject("select count(*) from (select t.assigned_officer_id"
                    + TASKS + taskScope.where() + ACTIVE + " and t.assigned_officer_id is not null"
                    + " group by t.assigned_officer_id having count(*) >= :overload) officers", params, Long.class);
            result.put("Officer workload", Map.of("OVERLOADED", overloaded));
        }
        if (oversight || actor.role() == SgdtsRole.FINANCE_OFFICER) {
            String jobs = CASES + " join payment_jobs j on j.application_id=a.id ";
            result.put("Payment jobs", group("j.status", jobs, scope, ""));
            result.put("Payment retries", Map.of("RETRIED_JOBS", count(jobs, scope, " and j.attempt_count>1")));
            result.put("Payment reconciliation", Map.of("INCONSISTENT_SUCCESSFUL_JOBS", count(
                    jobs + " join disbursement_stages stage on stage.id=j.stage_id ", scope,
                    " and j.status='SUCCESS' and (j.transaction_reference is null or stage.status<>'DISBURSED')")));
            String batches = " from payment_batches pb where exists (select 1" + jobs + scope.where()
                    + " and j.batch_id=pb.id)";
            if (actor.role() == SgdtsRole.FINANCE_OFFICER) {
                batches += """
                        and not exists (select 1 from payment_jobs other where other.batch_id=pb.id
                            and not exists (select 1 from verification_tasks assigned where assigned.application_id=other.application_id
                            and assigned.stage='FINANCE_REVIEW' and lower(assigned.assigned_officer_id)=:officer
                            and exists (select 1 from sanction_orders o where o.application_id=other.application_id)))
                        """;
            }
            result.put("Payment batches", group("pb.status", batches,
                    new AnalyticsRepository.Scope("", scope.parameters()), ""));
        }
        return ApiResponse.success(result);
    }

    @GetMapping("/tasks")
    public ApiResponse<PagedResponse<Task>> tasks(
            @AuthenticationPrincipal AccountPrincipal actor, @jakarta.validation.Valid @ModelAttribute AnalyticsFilter filter,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "25") int size,
            @RequestParam(defaultValue = "false") boolean escalations, @RequestParam(required = false) String sla) {
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("Invalid monitoring page");
        var scope = taskScope(actor, scope(actor, filter), escalations);
        var params = new LinkedHashMap<>(scope.parameters());
        params.put("limit", size);
        params.put("offset", (long) page * size);
        params.put("sla", sla);
        String where = scope.where() + (escalations ? " and t.escalation_level<>'NONE'" : ACTIVE);
        if (sla != null) where += " and (" + SLA + ")=:sla and t.due_at is not null";
        long count = jdbc.queryForObject("select count(*)" + TASKS + where, params, Long.class);
        var rows = jdbc.query("""
                select t.id, t.application_id, t.stage, t.status, t.assigned_officer_id, t.created_at,
                       t.due_at, t.completed_at, t.escalation_level, t.escalated_at, t.escalation_acknowledged_at,
                       t.escalation_original_assignee, t.escalated_to, a.reference_number,
                """ + SLA + " as sla" + TASKS + where
                + " order by t.due_at, t.id limit :limit offset :offset", params, (rs, row) -> {
                    var due = rs.getObject("due_at", LocalDateTime.class);
                    var completed = rs.getObject("completed_at", LocalDateTime.class);
                    var acknowledged = rs.getObject("escalation_acknowledged_at", LocalDateTime.class);
                    String status = rs.getString("status");
                    String level = rs.getString("escalation_level");
                    boolean resolved = status.equals("COMPLETED") || status.equals("CANCELLED");
                    var end = completed == null ? LocalDateTime.now(clock) : completed;
                    return new Task(rs.getObject("id", UUID.class), rs.getObject("application_id", UUID.class),
                            rs.getString("reference_number"), rs.getString("stage"), status, rs.getString("assigned_officer_id"),
                            rs.getObject("created_at", LocalDateTime.class), due, completed,
                            due == null ? null : Math.max(0, java.time.Duration.between(due, end).toMinutes()),
                            due == null || resolved ? null : rs.getString("sla"), level,
                            level.equals("NONE") ? null : resolved ? "RESOLVED" : acknowledged == null ? "OPEN" : "ACKNOWLEDGED",
                            rs.getObject("escalated_at", LocalDateTime.class), acknowledged,
                            rs.getString("escalation_original_assignee"), rs.getString("escalated_to"));
                });
        return ApiResponse.success(PagedResponse.of(rows, page, size, count, (int) Math.ceil((double) count / size)));
    }

    private AnalyticsRepository.Scope scope(AccountPrincipal actor, AnalyticsFilter filter) {
        if (actor == null || actor.role() == SgdtsRole.BENEFICIARY) {
            throw new AccessDeniedException("Operational access is required");
        }
        if (!filter.isValidRange()) {
            throw new BusinessException("Invalid monitoring date range");
        }
        var now = LocalDateTime.now(clock);
        if (actor.role() == SgdtsRole.FIELD_OFFICER || actor.role() == SgdtsRole.FIELD_VERIFICATION_OFFICER) {
            if (actor.officerId() == null || actor.officerId().isBlank()) throw new AccessDeniedException("Officer identity is required");
            var params = new LinkedHashMap<String, Object>();
            params.put("officer", actor.officerId().toLowerCase(Locale.ROOT));
            params.put("now", now);
            params.put("soon", now.plusHours(com.sgdts.sgdts.verification.EscalationService.DEADLINE_WARNING_HOURS));
            String where = " where 1=1";
            if (filter.fromDate() != null) {
                where += " and coalesce(a.submitted_at,a.created_at)>=:fromDate";
                params.put("fromDate", filter.fromDate().atStartOfDay());
            }
            if (filter.toDate() != null) {
                where += " and coalesce(a.submitted_at,a.created_at)<:toDate";
                params.put("toDate", filter.toDate().plusDays(1).atStartOfDay());
            }
            return new AnalyticsRepository.Scope(where, params);
        }
        var scope = analytics.scope(filter, actor, null);
        scope.parameters().put("soon", now.plusHours(com.sgdts.sgdts.verification.EscalationService.DEADLINE_WARNING_HOURS));
        return scope;
    }

    private AnalyticsRepository.Scope taskScope(AccountPrincipal actor, AnalyticsRepository.Scope scope, boolean escalations) {
        String restricted = switch (actor.role()) {
            case FIELD_VERIFICATION_OFFICER -> " and lower(t.assigned_officer_id)=:officer and t.stage='FIELD_VERIFICATION'";
            case FIELD_OFFICER -> """
                    and (lower(t.assigned_officer_id)=:officer or (t.stage='FIELD_VERIFICATION' and exists
                      (select 1 from verification_tasks initial where initial.application_id=t.application_id
                       and initial.stage='INITIAL_REVIEW' and initial.status='COMPLETED' and initial.decision='APPROVE'
                       and lower(initial.assigned_officer_id)=:officer)))
                    """;
            case DISTRICT_OFFICER -> escalations
                    ? " and (t.stage='DISTRICT_REVIEW' or lower(t.escalated_to)=:supervisor)" : " and t.stage='DISTRICT_REVIEW'";
            case SANCTIONING_OFFICER -> " and t.stage='SENIOR_APPROVAL' and lower(t.assigned_officer_id)=:officer";
            case FINANCE_OFFICER -> " and t.stage='FINANCE_REVIEW' and lower(t.assigned_officer_id)=:officer";
            default -> "";
        };
        var parameters = new LinkedHashMap<>(scope.parameters());
        if (escalations && actor.role() == SgdtsRole.DISTRICT_OFFICER) {
            parameters.put("supervisor", actor.officerId().toLowerCase(Locale.ROOT));
        }
        return new AnalyticsRepository.Scope(scope.where() + restricted, parameters);
    }

    private Map<String, Long> group(String field, String from, AnalyticsRepository.Scope scope, String condition) {
        Map<String, Long> result = new TreeMap<>();
        jdbc.query("select metric_key, count(*) from (select " + field + " as metric_key"
                        + from + scope.where() + condition + ") grouped_metrics group by metric_key",
                scope.parameters(), rs -> { result.put(rs.getString(1), rs.getLong(2)); });
        return result;
    }

    private long count(String from, AnalyticsRepository.Scope scope, String condition) {
        return jdbc.queryForObject("select count(*)" + from + scope.where() + condition, scope.parameters(), Long.class);
    }

    public record Task(UUID id, UUID applicationId, String applicationReference, String stage, String status,
                       String owner, LocalDateTime createdAt, LocalDateTime dueAt, LocalDateTime completedAt,
                       Long overdueMinutes, String sla, String escalationLevel, String escalationStatus,
                       LocalDateTime escalatedAt, LocalDateTime acknowledgedAt, String originalAssignee, String escalatedTo) {}
}
