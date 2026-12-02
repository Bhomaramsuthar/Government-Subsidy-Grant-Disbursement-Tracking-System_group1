package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

@Service @RequiredArgsConstructor @Transactional
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserAccountRepository users;
    private final UserSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;

    public LoginResponse login(LoginRequest request) {
        UserAccount user=users.findByEmailIgnoreCase(request.email().trim()).orElseThrow(AuthService::invalidLogin);
        if(!user.isActive() || !passwordEncoder.matches(request.password(), user.getPasswordHash())) throw invalidLogin();
        byte[] bytes=new byte[32]; RANDOM.nextBytes(bytes);
        String token=Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        LocalDateTime expires=LocalDateTime.now().plusHours(8);
        sessions.save(UserSession.builder().userId(user.getId()).tokenHash(hash(token)).expiresAt(expires).build());
        return new LoginResponse(token, expires, new Identity(user.getId(),user.getEmail(),user.getRole(),user.getOfficerId(),user.getBeneficiaryId()));
    }

    @Transactional(readOnly=true)
    public UserAccount authenticate(String token) {
        if(token==null || token.isBlank()) return null;
        return sessions.findByTokenHashAndRevokedAtIsNull(hash(token))
                .filter(s->s.getExpiresAt().isAfter(LocalDateTime.now()))
                .flatMap(s->users.findById(s.getUserId())).filter(UserAccount::isActive).orElse(null);
    }

    public void logout(String token) {
        if(token==null || token.isBlank()) return;
        sessions.findByTokenHashAndRevokedAtIsNull(hash(token)).ifPresent(s->{s.setRevokedAt(LocalDateTime.now());sessions.save(s);});
    }

    private static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch(Exception e){throw new IllegalStateException("SHA-256 is unavailable",e);}
    }
    private static BusinessException invalidLogin(){return new BusinessException("Email or password is incorrect");}
    public record LoginRequest(String email,String password) { }
    public record Identity(java.util.UUID id,String email,SgdtsRole role,String officerId,java.util.UUID beneficiaryId) { }
    public record LoginResponse(String accessToken,LocalDateTime expiresAt,Identity user) { }
}
