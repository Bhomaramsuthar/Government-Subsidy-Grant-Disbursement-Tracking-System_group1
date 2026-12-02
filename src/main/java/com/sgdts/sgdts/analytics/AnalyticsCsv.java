package com.sgdts.sgdts.analytics;

import com.sgdts.sgdts.analytics.dto.AnalyticsReport;
import java.util.List;
import java.util.stream.Collectors;

final class AnalyticsCsv {
    private AnalyticsCsv() {}

    static String render(AnalyticsReport report) {
        var csv = new StringBuilder();
        var filters = report.filters();
        line(csv, "Report", "SGDTS analytics and financial report");
        line(csv, "Generated at", report.generatedAt());
        line(csv, "Reporting timezone", report.timeZone());
        line(csv, "Currency", report.currency());
        line(csv, "Period basis", "Application submitted date, or creation date for unsubmitted applications");
        line(csv, "From (inclusive)", filters.fromDate());
        line(csv, "To (inclusive)", filters.toDate());
        line(csv, "State", filters.state());
        line(csv, "District", filters.district());
        line(csv, "Scheme IDs", filters.schemeId());
        line(csv, "Application status", filters.status());
        line(csv, "Officer category (workload)", filters.officerType());
        line(csv, "Officer active (workload)", filters.officerActive());
        int metricRows = report.summary().metrics().size();
        for (var section : List.of(report.schemes(), report.regions(), report.monthly(), report.workflow(), report.conversions(), report.workload(), report.auditActivity())) {
            metricRows += section.stream().mapToInt(row -> row.metrics().size()).sum();
        }
        line(csv, "Data rows", metricRows);
        line(csv, "Section", "Key", "Label", "Metric", "Value");
        rows(csv, "Summary", List.of(report.summary()));
        rows(csv, "Scheme", report.schemes());
        rows(csv, "Region", report.regions());
        rows(csv, "Submission month", report.monthly());
        rows(csv, "Workflow", report.workflow());
        rows(csv, "Workflow conversion", report.conversions());
        rows(csv, "Officer workload", report.workload());
        rows(csv, "Application audit activity", report.auditActivity());
        return csv.toString();
    }

    private static void rows(StringBuilder csv, String section, List<AnalyticsReport.Row> rows) {
        for (var row : rows) {
            row.metrics().forEach((metric, value) -> line(csv, section, row.key(), row.label(), metric, value.toPlainString()));
        }
    }

    private static void line(StringBuilder csv, Object... values) {
        csv.append(java.util.Arrays.stream(values).map(value -> encode(value == null ? "" : value.toString()))
                .collect(Collectors.joining(","))).append("\r\n");
    }

    private static String encode(String value) {
        String trimmed = value.stripLeading();
        if (!value.matches("-?[0-9]+(\\.[0-9]+)?")
                && (!trimmed.isEmpty() && "=+-@".indexOf(trimmed.charAt(0)) >= 0
                    || !value.isEmpty() && "\t\r\n".indexOf(value.charAt(0)) >= 0)) {
            value = "'" + value;
        }
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }
}
