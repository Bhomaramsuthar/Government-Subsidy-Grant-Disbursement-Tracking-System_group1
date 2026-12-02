package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/operations")
@RequiredArgsConstructor
public class AdminOperationsController {
    private final JdbcTemplate jdbc;
    private final Environment environment;

    @GetMapping("/metrics")
    public ApiResponse<Map<String,Object>> metrics() {
        return ApiResponse.success(Map.of(
            "workload", jdbc.queryForMap("""
                select count(case when workload>=? then 1 end) as "overloaded_officers",
                       count(case when breached>0 then 1 end) as "officers_with_sla_breaches"
                from (select lower(t.assigned_officer_id),count(*) workload,
                      count(case when t.due_at<current_timestamp then 1 end) breached
                      from verification_tasks t join user_accounts a on lower(a.officer_id)=lower(t.assigned_officer_id)
                      where a.active=true and t.status not in ('COMPLETED','CANCELLED')
                      group by lower(t.assigned_officer_id)) queue
                """, overloadThreshold()),
            "users", jdbc.queryForMap("""
                select count(*) as "total", count(case when active then 1 end) as "active",
                count(case when not active and pending_activation then 1 end) as "pending",
                count(case when not active and not pending_activation then 1 end) as "suspended" from user_accounts
                """),
            "roles", jdbc.queryForList("""
                select role as "role", count(*) as "total" from user_accounts group by role order by role
                """),
            "compliance", jdbc.queryForMap("""
                select count(case when status='OVERDUE' or
                    (status in ('PENDING','REJECTED') and due_date < current_date) then 1 end) as "overdue",
                    count(case when status in ('SUBMITTED','UNDER_REVIEW') then 1 end) as "pending_verification",
                    (select count(*) from non_compliance_flags where severity='CRITICAL' and status='OPEN') as "critical_flags"
                from compliance_requirements
                """),
            "officers", jdbc.queryForMap("""
                select count(*) as "total", count(case when p.active and a.active and p.availability='AVAILABLE'
                    and (((p.effective_from is null or p.effective_from <= current_date)
                          and (p.effective_until is null or p.effective_until >= current_date))
                        or exists (select 1 from officer_jurisdictions x join analytics_jurisdictions d on d.id=x.district_id
                                   where x.account_id=a.id and x.role=a.role and x.primary_assignment=false and d.active=true
                                   and x.effective_from<=current_date and (x.effective_until is null or x.effective_until>=current_date)))
                    then 1 end) as "available",
                    count(case when not p.active or a.active is null or not a.active or p.availability='INACTIVE' then 1 end)
                    as "inactive"
                from officer_profiles p left join user_accounts a on lower(a.officer_id)=lower(p.officer_id)
                """),
            "jurisdictions", jdbc.queryForList("""
                select p.state_code as "state", p.district_code as "district", count(*) as "total"
                from officer_profiles p join user_accounts a on lower(a.officer_id)=lower(p.officer_id)
                where p.active and a.active group by p.state_code,p.district_code
                order by count(*) desc,p.state_code,p.district_code limit 10
                """),
            "activity", jdbc.queryForList("""
                select id as "id", action as "action", occurred_at as "occurredAt", outcome as "outcome"
                from operational_audit_events where actor_role='ADMINISTRATOR' or action='OFFICER_INVITATION_DELIVERY'
                order by occurred_at desc,id desc limit 8
                """),
            "applications", jdbc.queryForMap("""
                select (select count(*) from grant_application) as "total",
                count(distinct case when assigned_officer_id is null then application_id end) as "unassigned",
                count(case when stage in ('INITIAL_REVIEW','FIELD_VERIFICATION') then 1 end) as "verification",
                count(case when stage='DISTRICT_REVIEW' then 1 end) as "district",
                count(case when stage='SENIOR_APPROVAL' then 1 end) as "sanction",
                count(case when stage='FINANCE_REVIEW' then 1 end) as "finance",
                count(distinct case when due_at < current_timestamp then assigned_officer_id end) as "officers_overdue"
                from verification_tasks where status not in ('COMPLETED','CANCELLED')
                """)));
    }

    @GetMapping("/configuration")
    public ApiResponse<List<Setting>> configuration() {
        return ApiResponse.success(List.of(setting("sgdts.compliance.interval-ms"), setting("sgdts.compliance.time-zone"),
                setting("sgdts.payment.max-attempts"),new Setting("sgdts.admin.overload-threshold",
                        Integer.toString(overloadThreshold()),"Application configuration")));
    }

    private int overloadThreshold() {
        int threshold=environment.getProperty("sgdts.admin.overload-threshold",Integer.class,20);
        if (threshold<1) throw new IllegalStateException("Officer overload threshold must be positive");
        return threshold;
    }

    private Setting setting(String key) {
        return new Setting(key, environment.getRequiredProperty(key), "Application configuration");
    }

    public record Setting(String key,String value,String source) {}
}
