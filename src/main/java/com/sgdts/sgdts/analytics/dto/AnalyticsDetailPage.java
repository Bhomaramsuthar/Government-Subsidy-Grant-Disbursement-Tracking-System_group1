package com.sgdts.sgdts.analytics.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record AnalyticsDetailPage(int page, int size, boolean hasNext, List<Entry> entries) {
    public enum Type { COMPLIANCE, SANCTIONS, DISBURSEMENTS }

    public record Entry(String applicationReference, String scheme, String record, String status,
                        LocalDateTime occurredAt, BigDecimal amount) {}
}
