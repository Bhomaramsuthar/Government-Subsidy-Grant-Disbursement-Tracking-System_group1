package com.sgdts.sgdts.compliance.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VerifyComplianceRequest {

    private String verifiedBy;

    @Builder.Default
    private boolean approved = true;

    private String remarks;
}
