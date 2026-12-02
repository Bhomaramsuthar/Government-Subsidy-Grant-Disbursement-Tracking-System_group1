package com.sgdts.sgdts.application.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;

@Data
public class CreateApplicationRequest {

    @NotNull(message = "Beneficiary ID is required")
    private UUID beneficiaryId;

    @NotNull(message = "Scheme ID is required")
    private UUID schemeId;

    @NotNull(message = "Requested amount is required")
    @DecimalMin(value = "0.01", message = "Requested amount must be positive")
    @jakarta.validation.constraints.Digits(integer = 17, fraction = 2)
    private BigDecimal requestedAmount;

    /** Free-form eligibility input data keyed by criterion ID. */
    @jakarta.validation.constraints.Size(max = 100)
    private Map<@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 120) String,
            @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Size(max = 1000) String> eligibilityData;
}
