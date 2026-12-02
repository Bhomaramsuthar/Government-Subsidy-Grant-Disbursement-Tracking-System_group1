package com.sgdts.sgdts.compliance.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class SubmitComplianceRequest {

    private String submittedBy;

    private String remarks;
    private java.util.UUID documentId;
}
