package com.sgdts.sgdts.security;

import com.sgdts.sgdts.beneficiary.BeneficiaryService;
import com.sgdts.sgdts.beneficiary.dto.RegisterBeneficiaryRequest;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.ConflictException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class BeneficiaryRegistrationController {
    private final BeneficiaryService beneficiaries;
    private final com.sgdts.sgdts.beneficiary.JurisdictionDirectory directory;
    private final UserAccountRepository accounts;
    private final PasswordEncoder encoder;

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ApiResponse<UUID> register(@Valid @RequestBody Registration request) {
        String email = request.profile().getEmail().trim().toLowerCase(Locale.ROOT);
        if (accounts.existsByEmailIgnoreCase(email)) {
            throw new ConflictException("An account or profile already exists for this email");
        }
        AuthService.validateNewPassword(request.password());
        var location = directory.resolve(request.profile().getState(), request.profile().getDistrict());
        request.profile().setState(location.state());
        request.profile().setDistrict(location.district());
        var profile = beneficiaries.register(request.profile());
        accounts.save(UserAccount.builder().email(email).passwordHash(encoder.encode(request.password()))
                .role(SgdtsRole.BENEFICIARY).beneficiaryId(profile.getId()).build());
        return ApiResponse.success("Beneficiary account created", profile.getId());
    }

    public record Registration(@NotNull @Valid RegisterBeneficiaryRequest profile, @NotBlank String password) {}
}
