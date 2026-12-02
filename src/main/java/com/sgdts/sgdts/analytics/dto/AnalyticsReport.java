package com.sgdts.sgdts.analytics.dto;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;

public record AnalyticsReport(OffsetDateTime generatedAt, String timeZone, String currency,
                              AnalyticsFilter filters, Row summary, List<Row> schemes,
                              List<Row> regions, List<Row> monthly, List<Row> workflow, List<Row> conversions, List<Row> workload, List<Row> auditActivity) {
    public record Row(String key, String label, Map<String, BigDecimal> metrics) {
        public BigDecimal value(String name) {
            return metrics.getOrDefault(name, BigDecimal.ZERO);
        }
    }
}
