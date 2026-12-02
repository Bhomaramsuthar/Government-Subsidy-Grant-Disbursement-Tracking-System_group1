package com.sgdts.sgdts.analytics;

import com.sgdts.sgdts.analytics.dto.AnalyticsDetailPage;
import com.sgdts.sgdts.analytics.dto.AnalyticsFilter;
import com.sgdts.sgdts.analytics.dto.RegionalAnalyticsResponse;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.analytics.dto.AnalyticsReport;
import com.sgdts.sgdts.analytics.dto.AnalyticsReport.Row;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.SgdtsRole;
import com.sgdts.sgdts.verification.OfficerProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.*;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class AnalyticsService {
    private static final String APPLICATION_PERIOD = "coalesce(a.submitted_at,a.created_at)";
    private static final String STATE = "coalesce(nullif(lower(trim(b.state)),''),'Unspecified')";
    private static final String DISTRICT = "coalesce(nullif(lower(trim(b.district)),''),'Unspecified')";
    private static final String OVERDUE = "(c.status='OVERDUE' or (c.due_date<:today and c.status not in ('VERIFIED','WAIVED')))";
    private final AnalyticsRepository repository;
    private final OfficerProfileRepository officers;
    private final Clock clock;

    public AnalyticsReport report(AnalyticsFilter filters, AccountPrincipal actor) {
        var scope = scope(filters, actor, null);
        var summary = totals("'India'", false, scope).getFirst();
        var schemeNames = repository.schemeNames(scope);
        var schemes = totals("cast(s.id as varchar(36))", true, scope).stream()
                .map(row -> new Row(row.key(), schemeNames.get(row.key()), row.metrics()))
                .sorted(Comparator.comparing(Row::label).thenComparing(Row::key))
                .toList();
        var regions = totals(regionGroup(filters, actor), true, scope);
        var monthly = grouped("cast(extract(year from " + APPLICATION_PERIOD + ") as integer)*100"
                        + "+cast(extract(month from " + APPLICATION_PERIOD + ") as integer)",
                "count(*) applications, sum(case when a.status='APPROVED' then 1 else 0 end) approved,"
                        + " sum(case when a.status='REJECTED' then 1 else 0 end) rejected", "", scope);
        var workflow = grouped("coalesce(a.current_verification_stage,a.status)", "count(*) applications", "", scope);
        return new AnalyticsReport(OffsetDateTime.now(clock), clock.getZone().getId(), "INR", filters,
                new Row("summary", "Reporting scope", summary.metrics()), schemes, regions, monthly, workflow, conversions(scope),
                actor.role() == SgdtsRole.ADMINISTRATOR ? workload(scope, filters) : List.of(),
                actor.role() == SgdtsRole.ADMINISTRATOR || actor.role() == SgdtsRole.AUDITOR
                        ? grouped("v.action", "count(*) events", "join operational_audit_events v on v.application_id=a.id ", scope)
                        : List.of());
    }

    private List<Row> conversions(AnalyticsRepository.Scope scope) {
        return grouped("t.stage", """
                count(distinct t.application_id) entered,
                count(distinct case when t.status='COMPLETED' then t.application_id end) completed,
                count(distinct case when t.decision='APPROVE' and t.status='COMPLETED' then t.application_id end) advanced
                """, "join verification_tasks t on t.application_id=a.id and t.historical_order_review=false ", scope);
    }

    private List<Row> workload(AnalyticsRepository.Scope scope, AnalyticsFilter filters) {
        var where = new StringBuilder(scope.where());
        var parameters = new LinkedHashMap<>(scope.parameters());
        if (filters.officerType() != null) bind(where, parameters, "p.officer_type=:officerType", "officerType", filters.officerType().name());
        if (filters.officerActive() != null) bind(where, parameters, "p.active=:officerActive", "officerActive", filters.officerActive());
        var rows = grouped("p.officer_id", """
                count(*) assigned_tasks, count(distinct a.id) assigned_cases,
                sum(case when t.status in ('PENDING','ESCALATED') then 1 else 0 end) pending_tasks,
                sum(case when t.status='COMPLETED' then 1 else 0 end) completed_tasks,
                sum(case when t.status in ('PENDING','ESCALATED') and t.due_at<:now then 1 else 0 end) overdue_tasks,
                sum(case when t.status='COMPLETED' and t.due_at is not null and t.completed_at is not null
                    then 1 else 0 end) measured_sla,
                sum(case when t.status='COMPLETED' and t.completed_at<=t.due_at then 1 else 0 end) within_sla,
                avg(case when t.status='COMPLETED' and t.completed_at>=t.assigned_at then
                    (extract(epoch from t.completed_at)-extract(epoch from t.assigned_at))/3600.0 end) average_task_hours,
                sum(coalesce(v.reassigned,0)) reassignments,
                sum(coalesce(h.escalations,0)) escalations
                """, """
                join verification_tasks t on t.application_id=a.id
                join officer_profiles p on lower(p.officer_id)=lower(t.assigned_officer_id)
                left join (select task_id, count(*) reassigned from verification_audit_events
                    where action='TASK_REASSIGNED' group by task_id) v on v.task_id=t.id
                left join (select task_id, count(*) escalations from task_escalation_history
                    group by task_id) h on h.task_id=t.id
                """, new AnalyticsRepository.Scope(where.toString(), parameters));
        rows.forEach(row -> row.metrics().put("sla_percentage", percent(row.value("within_sla"), row.value("measured_sla"))));
        return rows;
    }

    public AnalyticsDetailPage details(AnalyticsFilter filters, AccountPrincipal actor,
                                       AnalyticsDetailPage.Type type, int page, int size) {
        var scope = scope(filters, actor, null);
        if (actor.role() != SgdtsRole.ADMINISTRATOR && actor.role() != SgdtsRole.AUDITOR
                && actor.role() != SgdtsRole.FINANCE_OFFICER) {
            throw new AccessDeniedException("This role cannot access detailed analytics records");
        }
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("Page size must be between 1 and 100");
        return repository.details(type, scope, page, size);
    }

    public Row summary(AnalyticsFilter filters, AccountPrincipal actor, UUID applicationId) {
        return totals("'Summary'", false, scope(filters, actor, applicationId)).getFirst();
    }

    public List<RegionalAnalyticsResponse> legacyRegions(AnalyticsFilter filters, AccountPrincipal actor) {
        return totals(STATE + " || chr(31) || " + DISTRICT, true, scope(filters, actor, null)).stream()
                .map(row -> {
                    var region = row.key().split(String.valueOf((char) 31), 2);
                    return new RegionalAnalyticsResponse(region[0], region[1],
                            row.value("applications").longValueExact(), row.value("sanctioned"),
                            row.value("disbursed"), row.value("utilized"));
                }).toList();
    }

    private String regionGroup(AnalyticsFilter filters, AccountPrincipal actor) {
        return present(filters.state()) || actor.role() == SgdtsRole.DISTRICT_OFFICER ? DISTRICT : STATE;
    }

    AnalyticsRepository.Scope scope(AnalyticsFilter f, AccountPrincipal actor, UUID applicationId) {
        if (actor == null) throw new AccessDeniedException("Authentication is required");
        var where = new StringBuilder(" where 1=1 ");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("today", LocalDate.now(clock));
        params.put("now", LocalDateTime.now(clock));
        switch (actor.role()) {
            case ADMINISTRATOR, AUDITOR -> { }
            case DISTRICT_OFFICER, SANCTIONING_OFFICER, FINANCE_OFFICER -> {
                if (!present(actor.officerId())) throw new AccessDeniedException("Officer identity is required");
                if (actor.role() == SgdtsRole.DISTRICT_OFFICER) {
                    var profile = officers.findByOfficerIdIgnoreCase(actor.officerId())
                            .filter(p -> p.isActive() && present(p.getStateCode()) && present(p.getDistrictCode()))
                            .orElseThrow(() -> new AccessDeniedException("An active district jurisdiction is required"));
                    var jurisdiction = repository.jurisdiction(profile.getStateCode(), profile.getDistrictCode())
                            .orElseThrow(() -> new AccessDeniedException("The district profile has no reporting jurisdiction mapping"));
                    if ((present(f.state()) && !jurisdiction.state().equals(normalize(f.state())))
                            || (present(f.district()) && !jurisdiction.district().equals(normalize(f.district())))) {
                        throw new AccessDeniedException("The requested jurisdiction is outside your district");
                    }
                    bind(where, params, STATE + "=:officerState", "officerState", jurisdiction.state());
                    bind(where, params, DISTRICT + "=:officerDistrict", "officerDistrict", jurisdiction.district());
                } else {
                    String stage = actor.role() == SgdtsRole.FINANCE_OFFICER ? "FINANCE_REVIEW" : "SENIOR_APPROVAL";
                    bind(where, params, "exists (select 1 from verification_tasks t where t.application_id=a.id "
                            + "and lower(t.assigned_officer_id)=:officer and t.stage='" + stage + "')",
                            "officer", normalize(actor.officerId()));
                    if (actor.role() == SgdtsRole.FINANCE_OFFICER) {
                        where.append(" and exists (select 1 from sanction_orders o where o.application_id=a.id) ");
                    }
                }
            }
            default -> throw new AccessDeniedException("This role cannot access aggregate analytics");
        }
        if (f.fromDate() != null) bind(where, params, APPLICATION_PERIOD + ">=:fromDate", "fromDate", f.fromDate().atStartOfDay());
        if (f.toDate() != null) bind(where, params, APPLICATION_PERIOD + "<:toDate", "toDate", f.toDate().plusDays(1).atStartOfDay());
        if (present(f.state())) bind(where, params, STATE + "=:state", "state", regionValue(f.state()));
        if (present(f.district())) bind(where, params, DISTRICT + "=:district", "district", regionValue(f.district()));
        if (f.schemeId() != null && !f.schemeId().isEmpty()) bind(where, params, "a.scheme_id in (:schemes)", "schemes", f.schemeId());
        if (f.status() != null) bind(where, params, "a.status=:status", "status", f.status().name());
        if (applicationId != null) bind(where, params, "a.id=:applicationId", "applicationId", applicationId);
        return new AnalyticsRepository.Scope(where.toString(), params);
    }

    private List<Row> totals(String key, boolean grouped, AnalyticsRepository.Scope scope) {
        Map<String, Map<String, BigDecimal>> rows = new TreeMap<>();
        String groupBy = grouped ? " group by " + key : "";
        repository.aggregate(key + """
                , count(*) applications,
                sum(case when a.submitted_at is not null then 1 else 0 end) received,
                sum(case when e.outcome='ELIGIBLE' then 1 else 0 end) eligible,
                sum(case when a.current_verification_stage='DISTRICT_REVIEW' then 1 else 0 end) awaiting_district_review,
                sum(case when a.current_verification_stage='SENIOR_APPROVAL' then 1 else 0 end) awaiting_sanction,
                sum(case when a.current_verification_stage='FINANCE_REVIEW' then 1 else 0 end) awaiting_finance,
                avg(case when a.status in ('APPROVED','REJECTED','INELIGIBLE') and d.decided_at>=a.submitted_at
                    then (extract(epoch from d.decided_at)-extract(epoch from a.submitted_at))/3600.0 end) average_processing_hours,
                sum(case when a.submitted_at is not null and a.status in
                    ('SUBMITTED','ELIGIBILITY_REVIEW','UNDER_VERIFICATION','RETURNED_FOR_CORRECTION')
                    and a.submitted_at<:now then 1 else 0 end) pending,
                sum(case when a.submitted_at is not null and a.status in
                    ('SUBMITTED','ELIGIBILITY_REVIEW','UNDER_VERIFICATION','RETURNED_FOR_CORRECTION')
                    and extract(epoch from cast(:now as timestamp))-extract(epoch from a.submitted_at)>=2592000
                    then 1 else 0 end) pending_30_days
                """ + statusColumns(),
                """
                left join eligibility_assessments e on e.id=a.eligibility_assessment_id
                left join (select application_id, max(completed_at) decided_at from verification_tasks
                    where stage='SENIOR_APPROVAL' and decision in ('APPROVE','REJECT')
                    and historical_order_review=false group by application_id) d on d.application_id=a.id
                """, scope, groupBy, rows);
        add(key, "count(*) sanction_orders, sum(o.sanctioned_amount) original_sanctioned",
                "join sanction_orders o on o.application_id=a.id and o.decision='APPROVE' ", scope, groupBy, rows);
        add(key, "sum(x.amount) supplementary_sanctioned",
                "join disbursement_plans p on p.application_id=a.id join supplementary_sanctions x on x.plan_id=p.id ",
                scope, groupBy, rows);
        add(key, "count(distinct case when p.plan_status='COMPLETED' then a.id end) completed",
                "join disbursement_plans p on p.application_id=a.id ", scope, groupBy, rows);
        add(key, """
                sum(case when t.status='DISBURSED' then t.amount else 0 end) disbursed,
                sum(case when t.status='DISBURSED' then 1 else 0 end) disbursed_tranches,
                sum(case when t.status='DISBURSED' and j.id is null then 1 else 0 end) disbursed_without_successful_job,
                sum(case when t.status='READY' and p.plan_status='ACTIVE' then t.amount else 0 end) ready,
                sum(case when t.status not in ('DISBURSED','CANCELLED') and p.plan_status<>'CANCELLED'
                    then t.amount else 0 end) pending_disbursement
                """, """
                join disbursement_plans p on p.application_id=a.id
                join disbursement_stages t on t.plan_id=p.id
                left join payment_jobs j on j.stage_id=t.id and j.status='SUCCESS'
                """,
                scope, groupBy, rows);
        add(key, """
                count(distinct j.batch_id) payment_batches,
                sum(case when j.status='SUCCESS' then 1 else 0 end) successful_payments,
                sum(case when j.status='FAILED' then 1 else 0 end) failed_payments,
                sum(case when j.status='SUCCESS' then j.amount else 0 end) successful_payment_amount,
                sum(case when j.status='FAILED' then j.amount else 0 end) failed_payment_amount
                """, "join payment_jobs j on j.application_id=a.id ", scope, groupBy, rows);
        add(key, """
                sum(case when u.verification_status='VERIFIED' then u.amount_utilized else 0 end) utilized,
                sum(case when u.verification_status='PENDING' then 1 else 0 end) utilization_pending_review
                """, "join fund_utilizations u on u.application_id=a.id and (u.category is null or u.category<>'STAGE_DISBURSEMENT') ",
                scope, groupBy, rows);
        add(key, "count(*) compliance_requirements, " + countIf(OVERDUE, "compliance_overdue")
                        + ", " + counts("c.status", "compliance_", "PENDING", "SUBMITTED", "UNDER_REVIEW", "VERIFIED", "REJECTED", "WAIVED")
                        + ", avg(case when c.status='VERIFIED' and c.verified_at>=c.created_at then"
                        + " (extract(epoch from c.verified_at)-extract(epoch from c.created_at))/3600.0 end) compliance_resolution_hours",
                "join compliance_requirements c on c.application_id=a.id ", scope, groupBy, rows);
        add(key, "count(*) flags, " + countIf("f.status in ('OPEN','UNDER_REVIEW')", "active_flags")
                        + ", " + countIf("f.status='RESOLVED'", "resolved_flags")
                        + ", " + Arrays.stream(new String[]{"LOW","MEDIUM","HIGH","CRITICAL"})
                        .map(severity -> countIf("f.status in ('OPEN','UNDER_REVIEW') and f.severity='" + severity + "'", "severity_" + severity.toLowerCase(Locale.ROOT)))
                        .collect(java.util.stream.Collectors.joining(", "))
                        + ", avg(case when f.status='RESOLVED' and f.resolved_at>=f.created_at then"
                        + " (extract(epoch from f.resolved_at)-extract(epoch from f.created_at))/3600.0 end) flag_resolution_hours",
                "join non_compliance_flags f on f.application_id=a.id ", scope, groupBy, rows);
        add(key, "count(*) reminders, " + countIf("r.delivered_at is not null", "delivered_reminders")
                        + ", " + countIf("r.delivery_status='FAILED'", "failed_reminders"),
                "join compliance_requirements c on c.application_id=a.id join compliance_reminder_logs r on r.requirement_id=c.id ",
                scope, groupBy, rows);
        return rows.entrySet().stream().map(entry -> summarize(entry.getKey(), entry.getValue())).toList();
    }

    private List<Row> grouped(String key, String metrics, String joins, AnalyticsRepository.Scope scope) {
        Map<String, Map<String, BigDecimal>> rows = new TreeMap<>();
        add(key, metrics, joins, scope, " group by " + key, rows);
        return rows.entrySet().stream().map(e -> new Row(e.getKey(), e.getKey(), e.getValue())).toList();
    }

    private void add(String key, String metrics, String joins, AnalyticsRepository.Scope scope, String groupBy,
                     Map<String, Map<String, BigDecimal>> rows) {
        repository.aggregate(key + ", " + metrics, joins, scope, groupBy, rows);
    }

    private static String statusColumns() {
        return ", " + counts("a.status", "", "DRAFT", "SUBMITTED", "ELIGIBILITY_REVIEW", "UNDER_VERIFICATION",
                "RETURNED_FOR_CORRECTION", "APPROVED", "REJECTED", "INELIGIBLE", "CANCELLED");
    }

    private static String counts(String column, String prefix, String... values) {
        return Arrays.stream(values).map(value -> countIf(column + "='" + value + "'", prefix + value.toLowerCase(Locale.ROOT)))
                .collect(java.util.stream.Collectors.joining(", "));
    }

    private static String countIf(String predicate, String name) {
        return "coalesce(sum(case when " + predicate + " then 1 else 0 end),0) " + name;
    }

    private static Row summarize(String key, Map<String, BigDecimal> values) {
        var row = new Row(key, key, values);
        values.put("sanctioned", row.value("original_sanctioned").add(row.value("supplementary_sanctioned")));
        values.put("unutilized", row.value("disbursed").subtract(row.value("utilized")));
        values.put("utilization_percentage", percent(row.value("utilized"), row.value("disbursed")));
        values.put("approval_percentage", percent(row.value("approved"), row.value("received")));
        values.put("rejection_percentage", percent(row.value("rejected"), row.value("received")));
        values.put("average_original_sanction", divide(row.value("original_sanctioned"), row.value("sanction_orders")));
        values.put("average_tranche", divide(row.value("disbursed"), row.value("disbursed_tranches")));
        values.put("compliance_resolution_percentage", percent(row.value("compliance_verified"), row.value("compliance_requirements")));
        values.put("flag_resolution_percentage", percent(row.value("resolved_flags"), row.value("flags")));
        return row;
    }

    private static BigDecimal percent(BigDecimal numerator, BigDecimal denominator) {
        return divide(numerator.movePointRight(2), denominator);
    }

    private static BigDecimal divide(BigDecimal numerator, BigDecimal denominator) {
        return denominator.signum() == 0 ? BigDecimal.ZERO.setScale(2) : numerator.divide(denominator, 2, RoundingMode.HALF_UP);
    }

    private static void bind(StringBuilder where, Map<String, Object> params, String condition, String name, Object value) {
        where.append(" and ").append(condition).append(' ');
        params.put(name, value);
    }

    private static boolean present(String value) { return value != null && !value.isBlank(); }
    private static String normalize(String value) { return value.trim().toLowerCase(Locale.ROOT); }
    private static String regionValue(String value) { return value.equalsIgnoreCase("Unspecified") ? "Unspecified" : normalize(value); }
}
