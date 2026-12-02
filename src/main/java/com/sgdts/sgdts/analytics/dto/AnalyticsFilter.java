package com.sgdts.sgdts.analytics.dto;

import com.sgdts.sgdts.application.ApplicationStatus;
import com.sgdts.sgdts.verification.OfficerType;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Size;
import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record AnalyticsFilter(
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate fromDate,
        @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate toDate,
        @Size(max = 100) String state,
        @Size(max = 100) String district,
        @Size(max = 50) List<UUID> schemeId,
        ApplicationStatus status, OfficerType officerType, Boolean officerActive) {

    @AssertTrue(message = "Use an ordered date range and select a state before filtering by district")
    public boolean isValidRange() {
        return (fromDate == null || toDate == null || !fromDate.isAfter(toDate))
                && (toDate == null || toDate.getYear() < 9999)
                && (district == null || district.isBlank() || state != null && !state.isBlank());
    }
}
