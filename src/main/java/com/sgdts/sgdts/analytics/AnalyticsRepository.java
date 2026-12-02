package com.sgdts.sgdts.analytics;

import com.sgdts.sgdts.analytics.dto.AnalyticsDetailPage;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;

@Repository
@RequiredArgsConstructor
class AnalyticsRepository {
    private final NamedParameterJdbcTemplate jdbc;

    record Scope(String where, Map<String, Object> parameters) {}

    void aggregate(String select, String joins, Scope scope, String groupBy,
                   Map<String, Map<String, BigDecimal>> target) {
        String sql = "select " + select + " from grant_application a "
                + "join beneficiaries b on b.id=a.beneficiary_id "
                + "join schemes s on s.id=a.scheme_id " + joins + scope.where() + groupBy;
        jdbc.query(sql, scope.parameters(), rs -> {
            var columns = rs.getMetaData();
            var row = target.computeIfAbsent(rs.getString(1), key -> new LinkedHashMap<>());
            for (int i = 2; i <= columns.getColumnCount(); i++) {
                BigDecimal value = rs.getBigDecimal(i);
                row.put(columns.getColumnLabel(i).toLowerCase(java.util.Locale.ROOT),
                        value == null ? BigDecimal.ZERO : value);
            }
        });
    }

    Map<String, String> schemeNames(Scope scope) {
        var names = new LinkedHashMap<String, String>();
        jdbc.query("select distinct s.id, s.name from grant_application a "
                        + "join beneficiaries b on b.id=a.beneficiary_id "
                        + "join schemes s on s.id=a.scheme_id " + scope.where(),
                scope.parameters(), rs -> { names.put(rs.getString(1), rs.getString(2)); });
        return names;
    }

    record Jurisdiction(String state, String district) {}

    java.util.Optional<Jurisdiction> jurisdiction(String stateCode, String districtCode) {
        var rows = jdbc.query("""
                select lower(trim(state_name)), lower(trim(district_name))
                from analytics_jurisdictions
                where upper(trim(state_code))=upper(trim(:stateCode))
                  and upper(trim(district_code))=upper(trim(:districtCode))
                """, Map.of("stateCode", stateCode, "districtCode", districtCode),
                (rs, index) -> new Jurisdiction(rs.getString(1), rs.getString(2)));
        return rows.size() == 1 ? java.util.Optional.of(rows.getFirst()) : java.util.Optional.empty();
    }

    AnalyticsDetailPage details(AnalyticsDetailPage.Type type, Scope scope, int page, int size) {
        String source = switch (type) {
            case COMPLIANCE -> """
                    join (select id, application_id, cast(requirement_type as varchar(100)) record_type,
                                 status, cast(due_date as timestamp) occurred_at,
                                 cast(null as numeric(19,2)) amount
                          from compliance_requirements) d on d.application_id=a.id
                    """;
            case SANCTIONS -> """
                    join (select id, application_id, 'Sanction order' record_type, decision status,
                                 sanctioned_at occurred_at, sanctioned_amount amount
                          from sanction_orders) d on d.application_id=a.id
                    """;
            case DISBURSEMENTS -> """
                    join (select t.id, p.application_id, 'Tranche' record_type, t.status,
                                 coalesce(t.released_at,t.created_at) occurred_at, t.amount
                          from disbursement_stages t join disbursement_plans p on p.id=t.plan_id) d
                          on d.application_id=a.id
                    """;
        };
        var params = new LinkedHashMap<>(scope.parameters());
        params.put("limit", size + 1);
        params.put("offset", (long) page * size);
        var entries = jdbc.query("""
                select a.reference_number, s.name, d.record_type, d.status, d.occurred_at, d.amount
                from grant_application a join beneficiaries b on b.id=a.beneficiary_id
                join schemes s on s.id=a.scheme_id
                """ + source + scope.where()
                + " order by d.occurred_at desc, d.id limit :limit offset :offset", params,
                (rs, index) -> new AnalyticsDetailPage.Entry(rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getObject(5, java.time.LocalDateTime.class),
                        rs.getBigDecimal(6)));
        return new AnalyticsDetailPage(page, size, entries.size() > size,
                entries.subList(0, Math.min(entries.size(), size)));
    }
}
