package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.ConflictException;
import com.sgdts.sgdts.common.BusinessException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;
import java.util.UUID;

@RestController @RequestMapping("/api/v1/admin/accounts") @RequiredArgsConstructor
public class AccountProvisionController {
    private final UserAccountRepository accounts;
    private final PasswordEncoder encoder;

    @PostMapping
    public ResponseEntity<ApiResponse<AccountSummary>> create(@Valid @RequestBody CreateAccountRequest request) {
        String email=request.email().trim().toLowerCase();
        if(accounts.existsByEmailIgnoreCase(email)) throw new ConflictException("An account already exists for this email");
        if(isOfficer(request.role()) && (request.officerId()==null || request.officerId().isBlank())) {
            throw new BusinessException("Officer accounts require an officer ID");
        }
        if(request.role()==SgdtsRole.BENEFICIARY && request.beneficiaryId()==null) {
            throw new BusinessException("Beneficiary accounts require a beneficiary ID");
        }
        UserAccount saved=accounts.save(UserAccount.builder().email(email).passwordHash(encoder.encode(request.password()))
                .role(request.role()).officerId(request.officerId()).beneficiaryId(request.beneficiaryId()).active(true).build());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Account created",summary(saved)));
    }

    private boolean isOfficer(SgdtsRole role) {
        return switch(role) { case FIELD_OFFICER,FIELD_VERIFICATION_OFFICER,DISTRICT_OFFICER,SANCTIONING_OFFICER,FINANCE_OFFICER -> true; default -> false; };
    }
    private AccountSummary summary(UserAccount account) {
        return new AccountSummary(account.getId(),account.getEmail(),account.getRole(),account.getOfficerId(),account.getBeneficiaryId(),account.isActive());
    }
    public record CreateAccountRequest(@NotBlank @Email String email,@NotBlank @Size(min=12,max=128) String password,
            @NotNull SgdtsRole role,String officerId,UUID beneficiaryId) { }
    public record AccountSummary(UUID id,String email,SgdtsRole role,String officerId,UUID beneficiaryId,boolean active) { }
}
