package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/auth") @RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;
    @org.springframework.beans.factory.annotation.Autowired
    private com.sgdts.sgdts.audit.OperationalAuditService audit;
    @PostMapping("/login") public ResponseEntity<ApiResponse<AuthService.LoginResponse>> login(@Valid @RequestBody LoginBody body) {
        try {
            return ResponseEntity.ok(ApiResponse.success("Signed in",auth.login(new AuthService.LoginRequest(body.email(),body.password()))));
        } catch (com.sgdts.sgdts.common.BusinessException rejected) {
            if (audit != null) audit.record(null, "LOGIN", "AUTHENTICATION", java.util.UUID.randomUUID(), null,
                    "Credentials rejected", "FAILED", null);
            throw rejected;
        }
    }
    @PostMapping("/logout") public ResponseEntity<ApiResponse<Void>> logout(HttpServletRequest request) {
        String header=request.getHeader("Authorization");
        auth.logout(header!=null&&header.startsWith("Bearer ")?header.substring(7):null);
        return ResponseEntity.ok(ApiResponse.success("Signed out",null));
    }
    @PostMapping("/password")
    public ApiResponse<Void> changePassword(
            @org.springframework.security.core.annotation.AuthenticationPrincipal AccountPrincipal actor,
            @Valid @RequestBody PasswordChange body) {
        auth.changeBeneficiaryPassword(actor, body.currentPassword(), body.newPassword());
        return ApiResponse.success("Password changed. Sign in again.", null);
    }

    public record PasswordChange(@NotBlank @Size(max = 72) String currentPassword, @NotBlank @Size(max = 72) String newPassword) {}

    public record LoginBody(@NotBlank @Email @Size(max = 254) String email,@NotBlank @Size(max = 72) String password) { }
}
