package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.beneficiary.dto.BeneficiaryResponse;
import com.sgdts.sgdts.beneficiary.dto.RegisterBeneficiaryRequest;
import com.sgdts.sgdts.beneficiary.dto.UpdateBeneficiaryRequest;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.PagedResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/v1/beneficiaries")
@RequiredArgsConstructor
public class BeneficiaryController {

    private final BeneficiaryService beneficiaryService;
    @Autowired private ApplicationAccessService access;
    @Autowired(required = false) private JurisdictionDirectory directory;

    @PostMapping
    public ResponseEntity<ApiResponse<BeneficiaryResponse>> register(
            @Valid @RequestBody RegisterBeneficiaryRequest request,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireAdmin(principal);
        BeneficiaryResponse response = beneficiaryService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Beneficiary registered successfully", response));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<BeneficiaryResponse>> getById(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireBeneficiaryRead(id,principal);
        BeneficiaryResponse response = beneficiaryService.findById(id);
        return ResponseEntity.ok(ApiResponse.success(response));
    }

    @GetMapping("/{id}/exists")
    public ResponseEntity<ApiResponse<Boolean>> checkExists(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireBeneficiaryRead(id,principal);
        boolean exists = beneficiaryService.existsById(id);
        return ResponseEntity.ok(ApiResponse.success(exists));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<PagedResponse<BeneficiaryResponse>>> listAll(
            @RequestParam(defaultValue = "0") @jakarta.validation.constraints.Min(0) int page,
            @RequestParam(defaultValue = "20") @jakarta.validation.constraints.Min(1) @jakarta.validation.constraints.Max(100) int size,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireAdmin(principal);
        Pageable pageable = PageRequest.of(page, size);
        Page<BeneficiaryResponse> result = beneficiaryService.listAll(pageable);
        PagedResponse<BeneficiaryResponse> pagedResponse = PagedResponse.of(
                result.getContent(), result.getNumber(), result.getSize(),
                result.getTotalElements(), result.getTotalPages());
        return ResponseEntity.ok(ApiResponse.success(pagedResponse));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<BeneficiaryResponse>> update(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateBeneficiaryRequest request,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireBeneficiaryOwner(id,principal);
        if (principal.role() == com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY
                && (request.getState() != null || request.getDistrict() != null)) {
            var saved = beneficiaryService.findById(id);
            String state = request.getState() == null ? saved.getState() : request.getState().trim();
            String district = request.getDistrict() == null ? saved.getDistrict() : request.getDistrict().trim();
            if (!state.equals(saved.getState()) || !district.equals(saved.getDistrict())) {
                var selected = directory.resolve(state, district);
                request.setState(selected.state());
                request.setDistrict(selected.district());
            }
        }
        BeneficiaryResponse response = beneficiaryService.update(id, request);
        return ResponseEntity.ok(ApiResponse.success("Beneficiary updated successfully", response));
    }
}
