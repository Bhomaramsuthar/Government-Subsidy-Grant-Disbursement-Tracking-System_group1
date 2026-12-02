package com.sgdts.sgdts.scheme;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.PagedResponse;
import com.sgdts.sgdts.scheme.dto.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/schemes")
@RequiredArgsConstructor
public class SchemeController {

    private final SchemeService schemeService;
    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.sgdts.sgdts.application.ApplicationRepository applications;

    @PostMapping
    public ResponseEntity<ApiResponse<SchemeResponse>> createScheme(
            @Valid @RequestBody CreateSchemeRequest request) {
        SchemeResponse response = schemeService.createScheme(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Scheme created", response));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<SchemeResponse>> getScheme(@PathVariable UUID id,
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.sgdts.sgdts.security.AccountPrincipal actor) {
        var scheme = schemeService.getScheme(id);
        if (isBeneficiary(actor)) {
            if (scheme.getStatus() != SchemeStatus.ACTIVE && !applications.existsByBeneficiaryIdAndSchemeId(actor.beneficiaryId(), id)) {
                throw new com.sgdts.sgdts.common.NotFoundException("Scheme", id);
            }
            redactScheme(scheme);
        }
        return ResponseEntity.ok(ApiResponse.success(scheme));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<SchemeResponse>>> listSchemes(
            @RequestParam(required = false) SchemeStatus status,
            @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
            @RequestParam(defaultValue = "20") @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) int size,
            @RequestParam(required = false, name = "q") String query,
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.sgdts.sgdts.security.AccountPrincipal actor) {
        if (page < 0 || size < 1 || size > 100 || (query != null && query.length() > 160)) {
            throw new com.sgdts.sgdts.common.BusinessException("Invalid scheme page or search term");
        }
        Pageable pageable = PageRequest.of(page, size, Sort.by("createdAt").descending());
        Page<SchemeResponse> result = isBeneficiary(actor)
                ? schemeService.searchActiveSchemes(query, pageable) : schemeService.listSchemes(status, pageable);
        if (isBeneficiary(actor)) result = result.map(this::redactScheme);
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(result)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<SchemeResponse>> updateScheme(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateSchemeRequest request) {
        return ResponseEntity.ok(ApiResponse.success(schemeService.updateScheme(id, request)));
    }

    @GetMapping("/{id}/criteria")
    public ResponseEntity<ApiResponse<List<CriterionDto>>> getCriteria(@PathVariable UUID id,
            @org.springframework.security.core.annotation.AuthenticationPrincipal com.sgdts.sgdts.security.AccountPrincipal actor) {
        if (isBeneficiary(actor)) return ResponseEntity.ok(ApiResponse.success(getScheme(id, actor).getBody().getData().getCriteria()));
        return ResponseEntity.ok(ApiResponse.success(schemeService.getCriteria(id)));
    }

    @PutMapping("/{id}/criteria")
    public ResponseEntity<ApiResponse<SchemeResponse>> updateCriteria(
            @PathVariable UUID id,
            @RequestBody List<CriterionDto> criteria) {
        return ResponseEntity.ok(ApiResponse.success("Scheme criteria updated", schemeService.updateCriteria(id, criteria)));
    }

    @GetMapping("/{id}/routing-rules")
    public ResponseEntity<ApiResponse<List<RoutingRuleDto>>> getRoutingRules(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(schemeService.getRoutingRules(id)));
    }

    @PutMapping("/{id}/routing-rules")
    public ResponseEntity<ApiResponse<SchemeResponse>> updateRoutingRules(
            @PathVariable UUID id,
            @RequestBody List<RoutingRuleDto> rules) {
        return ResponseEntity.ok(ApiResponse.success("Scheme routing rules updated", schemeService.updateRoutingRules(id, rules)));
    }

    private boolean isBeneficiary(com.sgdts.sgdts.security.AccountPrincipal actor) {
        return actor != null && actor.role() == com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY;
    }

    private SchemeResponse redactScheme(SchemeResponse scheme) {
        scheme.setRoutingRules(List.of());
        scheme.getCriteria().forEach(criterion -> criterion.setWeight(null));
        return scheme;
    }

    @PostMapping("/{id}/activate")
    public ResponseEntity<ApiResponse<SchemeResponse>> activateScheme(
            @PathVariable UUID id,
            @RequestBody(required = false) ActivateSchemeRequest request) {
        return ResponseEntity.ok(ApiResponse.success("Scheme activated", schemeService.activateScheme(id)));
    }

    @PostMapping("/{id}/deactivate")
    public ResponseEntity<ApiResponse<SchemeResponse>> deactivateScheme(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success("Scheme deactivated", schemeService.deactivateScheme(id)));
    }
}
