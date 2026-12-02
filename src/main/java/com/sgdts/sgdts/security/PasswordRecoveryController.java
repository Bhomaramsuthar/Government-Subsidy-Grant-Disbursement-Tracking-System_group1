package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.ApiResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/auth/recovery")
@RequiredArgsConstructor
public class PasswordRecoveryController {
    private final PasswordRecoveryService recovery;

    @GetMapping
    public ApiResponse<Boolean> status() {
        return ApiResponse.success(recovery.enabled());
    }

    @PostMapping("/request")
    public ApiResponse<Void> request(@Valid @RequestBody RecoveryRequest body) {
        recovery.request(body.email());
        return ApiResponse.success("If recovery is available for this account, you will receive an email.", null);
    }

    @PostMapping("/reset")
    public ApiResponse<Void> reset(@Valid @RequestBody RecoveryReset body) {
        boolean invitation=recovery.reset(body.token(), body.password());
        return ApiResponse.success(invitation ? "Password set. An administrator must activate your account before you sign in."
                : "Password reset. You can now sign in.", null);
    }

    public record RecoveryRequest(@NotBlank @Email @Size(max = 254) String email) {}
    public record RecoveryReset(@NotBlank @Pattern(regexp = "[A-Za-z0-9_-]{43}") String token, @NotBlank @Size(max = 72) String password) {}
}
