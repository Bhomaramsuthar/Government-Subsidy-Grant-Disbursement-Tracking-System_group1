package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.ConflictException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth/administrator-setup")
public class AdministratorSetupController {
    private final UserAccountRepository accounts;
    private final PasswordEncoder encoder;
    private final String email;
    private final String key;

    public AdministratorSetupController(UserAccountRepository accounts, PasswordEncoder encoder,
            @Value("${sgdts.bootstrap.admin-email:}") String email,
            @Value("${SGDTS_BOOTSTRAP_SETUP_KEY:}") String key) {
        this.accounts = accounts;
        this.encoder = encoder;
        this.email = email.strip().toLowerCase(Locale.ROOT);
        this.key = key;
    }

    @GetMapping
    public ApiResponse<Boolean> status() {
        return ApiResponse.success(available());
    }

    @PostMapping
    public ApiResponse<String> setup(@Valid @RequestBody Setup request) {
        if (!available() || !MessageDigest.isEqual(key.getBytes(StandardCharsets.UTF_8),
                request.setupKey().getBytes(StandardCharsets.UTF_8))) {
            throw new BusinessException("Administrator setup is unavailable or the setup key is incorrect.");
        }
        AuthService.validateNewPassword(request.password());
        try {
            accounts.saveAndFlush(UserAccount.builder().email(email).passwordHash(encoder.encode(request.password()))
                    .role(SgdtsRole.ADMINISTRATOR).active(true).build());
        } catch (DataIntegrityViolationException conflict) {
            throw new ConflictException("An account already exists for the configured administrator email.");
        }
        return ApiResponse.success("Administrator account created.", email);
    }

    private boolean available() {
        return !email.isBlank() && key.length() >= 32
                && !accounts.existsByRole(SgdtsRole.ADMINISTRATOR)
                && !accounts.existsByEmailIgnoreCase(email);
    }

    public record Setup(@NotBlank @Size(max = 512) String setupKey, @NotBlank @Size(max = 72) String password) {}
}
