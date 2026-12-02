package com.sgdts.sgdts.eligibility;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.eligibility.dto.EligibilityAssessmentResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/applications")
@RequiredArgsConstructor
public class EligibilityController {

    private final EligibilityService eligibilityService;
    private final com.sgdts.sgdts.security.ApplicationAccessService access;

    @PostMapping("/{id}/eligibility-assessment")
    public ResponseEntity<ApiResponse<EligibilityAssessmentResponse>> assess(@PathVariable UUID id) {
        EligibilityAssessment assessment = eligibilityService.assessApplication(id);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Eligibility assessment complete",
                        EligibilityAssessmentResponse.from(assessment)));
    }

    @GetMapping("/{id}/eligibility-assessment")
    public ResponseEntity<ApiResponse<EligibilityAssessmentResponse>> getAssessment(@PathVariable UUID id,
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.sgdts.sgdts.security.AccountPrincipal actor) {
        access.requireRead(id,actor);
        EligibilityAssessment assessment = eligibilityService.getAssessment(id);
        var response = EligibilityAssessmentResponse.from(assessment);
        if (actor != null && actor.role() == com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY) {
            response.setAssessmentDetails(null);
            response.setTotalScore(null);
            response.setMaxPossibleScore(null);
            response.setNormalizedScore(null);
        }
        return ResponseEntity.ok(ApiResponse.success(response));
    }
}
