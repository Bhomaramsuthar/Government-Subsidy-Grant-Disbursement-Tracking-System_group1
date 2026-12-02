package com.sgdts.sgdts.analytics.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UtilizationAnalyticsResponse {

    private BigDecimal totalDisbursed;
    private BigDecimal totalUtilized;
    private BigDecimal utilizationPercentage;
    private BigDecimal pendingUtilization;
}
