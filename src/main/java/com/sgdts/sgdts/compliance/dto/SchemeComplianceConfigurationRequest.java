package com.sgdts.sgdts.compliance.dto;
import com.sgdts.sgdts.compliance.ComplianceRequirementType;import jakarta.validation.Valid;import jakarta.validation.constraints.*;import java.util.List;
public record SchemeComplianceConfigurationRequest(@NotEmpty List<@Valid Requirement> requirements){
 public record Requirement(@NotBlank @Size(max=80) String itemKey,@NotNull ComplianceRequirementType requirementType,@NotBlank @Size(max=180) String title,@Size(max=4000) String description,@Size(max=4000) String submissionInstructions,boolean mandatory,@Min(0) @Max(3650) int dueDaysAfterSubmission,@Size(max=500) String requiredDocumentTypes,@Size(max=120) String stageName,Boolean active){}
}
