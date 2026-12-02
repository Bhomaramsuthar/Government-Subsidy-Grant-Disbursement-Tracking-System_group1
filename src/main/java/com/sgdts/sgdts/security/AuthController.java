package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.ApiResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController @RequestMapping("/api/v1/auth") @RequiredArgsConstructor
public class AuthController {
    private final AuthService auth;
    @PostMapping("/login") public ResponseEntity<ApiResponse<AuthService.LoginResponse>> login(@Valid @RequestBody LoginBody body) {
        return ResponseEntity.ok(ApiResponse.success("Signed in",auth.login(new AuthService.LoginRequest(body.email(),body.password()))));
    }
    @PostMapping("/logout") public ResponseEntity<ApiResponse<Void>> logout(HttpServletRequest request) {
        String header=request.getHeader("Authorization");
        auth.logout(header!=null&&header.startsWith("Bearer ")?header.substring(7):null);
        return ResponseEntity.ok(ApiResponse.success("Signed out",null));
    }
    public record LoginBody(@NotBlank @Email String email,@NotBlank String password) { }
}
