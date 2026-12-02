package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.BusinessException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

@Service @Transactional
public class AuthService {
    private static final SecureRandom RANDOM = new SecureRandom();
    private final UserAccountRepository users;
    private final UserSessionRepository sessions;
    private final PasswordEncoder passwordEncoder;
    private final String dummyPasswordHash;
    @org.springframework.beans.factory.annotation.Autowired
    private com.sgdts.sgdts.audit.OperationalAuditService audit;

    public AuthService(UserAccountRepository users, UserSessionRepository sessions, PasswordEncoder passwordEncoder) {
        this.users = users;
        this.sessions = sessions;
        this.passwordEncoder = passwordEncoder;
        this.dummyPasswordHash = passwordEncoder.encode(newToken());
    }

    public LoginResponse login(LoginRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > 72) throw invalidLogin();
        UserAccount user = users.lockByEmail(request.email().trim()).orElse(null);
        String storedHash = user == null ? dummyPasswordHash : user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), storedHash);
        if (user == null || !user.isActive() || !passwordMatches) throw invalidLogin();
        String token = newToken();
        LocalDateTime expires=LocalDateTime.now().plusHours(8);
        sessions.save(UserSession.builder().userId(user.getId()).tokenHash(hash(token)).expiresAt(expires).build());
        recordAuthentication(user, "LOGIN");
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
        sessions.findByTokenHashAndRevokedAtIsNull(hash(token)).ifPresent(session -> {
            session.setRevokedAt(LocalDateTime.now());
            sessions.save(session);
            if (audit != null) users.findById(session.getUserId()).ifPresent(user -> recordAuthentication(user, "LOGOUT"));
        });
    }

    private void recordAuthentication(UserAccount user, String action) {
        if (audit != null) audit.record(new AccountPrincipal(user.getId(), user.getEmail(), user.getRole(),
                        user.getOfficerId(), user.getBeneficiaryId()),
                action, "USER_ACCOUNT", user.getId(), null, null, "SUCCESS", null);
    }

    public void changeBeneficiaryPassword(AccountPrincipal actor, String current, String replacement) {
        if (actor.role() != SgdtsRole.BENEFICIARY) {
            throw new org.springframework.security.access.AccessDeniedException("Beneficiary account required");
        }
        UserAccount user = users.lockByEmail(actor.email()).filter(account -> account.getId().equals(actor.id()))
                .filter(UserAccount::isActive).orElseThrow(AuthService::invalidLogin);
        if (!passwordEncoder.matches(current, user.getPasswordHash())) {
            throw new BusinessException("Current password is incorrect");
        }
        validateNewPassword(replacement);
        user.setPasswordHash(passwordEncoder.encode(replacement));
        user.setPasswordResetHash(null);
        user.setPasswordResetExpiresAt(null);
        sessions.revokeAll(user.getId(), LocalDateTime.now());
    }

    static void validateNewPassword(String password) {
        if (password.length() < 12 || password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new BusinessException("Use at least 12 characters and no more than 72 UTF-8 bytes");
        }
    }

    static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8))); }
        catch(Exception e){throw new IllegalStateException("SHA-256 is unavailable",e);}
    }
    private static BusinessException invalidLogin(){return new BusinessException("Email or password is incorrect");}
    public record LoginRequest(String email,String password) { }
    public record Identity(java.util.UUID id,String email,SgdtsRole role,String officerId,java.util.UUID beneficiaryId) { }
    public record LoginResponse(String accessToken,LocalDateTime expiresAt,Identity user) { }
}
