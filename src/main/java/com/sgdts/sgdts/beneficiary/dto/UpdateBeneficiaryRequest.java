package com.sgdts.sgdts.beneficiary.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateBeneficiaryRequest {

    @jakarta.validation.constraints.Size(min = 1, max = 255)
    @jakarta.validation.constraints.Pattern(regexp = "(?s).*\\S.*")
    private String fullName;
    @jakarta.validation.constraints.Pattern(regexp = "^[+0-9\\-\\s()]{7,20}$")
    private String phone;
    @jakarta.validation.constraints.Size(min = 1, max = 1000)
    @jakarta.validation.constraints.Pattern(regexp = "(?s).*\\S.*")
    private String address;
    @jakarta.validation.constraints.Size(min = 1, max = 255)
    @jakarta.validation.constraints.Pattern(regexp = "(?s).*\\S.*")
    private String district;
    @jakarta.validation.constraints.Size(min = 1, max = 255)
    @jakarta.validation.constraints.Pattern(regexp = "(?s).*\\S.*")
    private String state;
}
