package com.sgdts.sgdts.application.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.Map;

@Data
public class UpdateApplicationRequest {
    @jakarta.validation.constraints.DecimalMin("0.01")
    @jakarta.validation.constraints.Digits(integer = 17, fraction = 2)
    private BigDecimal requestedAmount;
    @jakarta.validation.constraints.Size(max = 100)
    private Map<@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 120) String,
            @jakarta.validation.constraints.NotNull @jakarta.validation.constraints.Size(max = 1000) String> eligibilityData;
}
