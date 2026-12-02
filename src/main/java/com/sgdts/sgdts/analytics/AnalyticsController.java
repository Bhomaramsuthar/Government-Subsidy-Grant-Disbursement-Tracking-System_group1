package com.sgdts.sgdts.analytics;

import com.sgdts.sgdts.analytics.dto.*;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.security.AccountPrincipal;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/analytics")
@RequiredArgsConstructor
public class AnalyticsController {
    private final AnalyticsService analytics;

    @GetMapping("/report")
    public ApiResponse<AnalyticsReport> report(@Valid @ModelAttribute AnalyticsFilter filters,
                                               @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(analytics.report(filters, actor));
    }

    @GetMapping(value = "/report.csv", produces = "text/csv")
    public ResponseEntity<byte[]> export(@Valid @ModelAttribute AnalyticsFilter filters,
                                         @AuthenticationPrincipal AccountPrincipal actor) {
        var report = analytics.report(filters, actor);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename("sgdts-analytics.csv").build().toString())
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(AnalyticsCsv.render(report).getBytes(StandardCharsets.UTF_8));
    }

    @GetMapping("/details")
    public ApiResponse<AnalyticsDetailPage> details(@Valid @ModelAttribute AnalyticsFilter filters,
                                                    @RequestParam AnalyticsDetailPage.Type type,
                                                    @RequestParam(defaultValue = "0") int page,
                                                    @RequestParam(defaultValue = "25") int size,
                                                    @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(analytics.details(filters, actor, type, page, size));
    }

    @GetMapping("/disbursement")
    public ApiResponse<DisbursementAnalyticsResponse> disbursement(@Valid @ModelAttribute AnalyticsFilter filters,
                                                                    @AuthenticationPrincipal AccountPrincipal actor) {
        var row = analytics.summary(filters, actor, null);
        return ApiResponse.success(new DisbursementAnalyticsResponse(row.value("applications").longValueExact(),
                row.value("approved").longValueExact(), row.value("sanctioned"), row.value("disbursed"), row.value("average_tranche")));
    }

    @GetMapping("/utilization")
    public ApiResponse<UtilizationAnalyticsResponse> utilization(@RequestParam(required = false) UUID applicationId,
                                                                  @Valid @ModelAttribute AnalyticsFilter filters,
                                                                  @AuthenticationPrincipal AccountPrincipal actor) {
        var row = analytics.summary(filters, actor, applicationId);
        return ApiResponse.success(new UtilizationAnalyticsResponse(row.value("disbursed"), row.value("utilized"),
                row.value("utilization_percentage"), row.value("unutilized")));
    }

    @GetMapping("/regional")
    public ApiResponse<List<RegionalAnalyticsResponse>> regional(@Valid @ModelAttribute AnalyticsFilter filters,
                                                                 @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(analytics.legacyRegions(filters, actor));
    }

    @GetMapping("/schemes")
    public ApiResponse<List<SchemeAnalyticsResponse>> schemes(@Valid @ModelAttribute AnalyticsFilter filters,
                                                              @AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(analytics.report(filters, actor).schemes().stream()
                .map(row -> new SchemeAnalyticsResponse(UUID.fromString(row.key()), row.label(),
                        row.value("applications").longValueExact(), row.value("approved").longValueExact(),
                        row.value("sanctioned"), row.value("disbursed"), row.value("utilized"))).toList());
    }
}
