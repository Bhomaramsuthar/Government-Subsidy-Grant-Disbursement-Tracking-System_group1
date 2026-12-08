package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.audit.OperationalAuditService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.web.util.UriComponentsBuilder;
import org.springframework.web.client.RestClient;
import org.springframework.http.client.JdkClientHttpRequestFactory;

import java.net.URI;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.net.http.HttpClient;
import java.util.List;
import java.util.Map;

@Service
@Slf4j
public class PasswordRecoveryService {
    private final UserAccountRepository accounts;
    private final UserSessionRepository sessions;
    private final PasswordEncoder encoder;
    private final ObjectProvider<JavaMailSender> mail;
    private final TaskExecutor executor;
    private final ApplicationEventPublisher events;
    private final Clock clock;
    private final OperationalAuditService audit;
    private final String sender;
    private final URI page;
    private final RestClient brevo;

    public PasswordRecoveryService(UserAccountRepository accounts, UserSessionRepository sessions, PasswordEncoder encoder,
            ObjectProvider<JavaMailSender> mail, @Qualifier("applicationTaskExecutor") TaskExecutor executor,
            ApplicationEventPublisher events, Clock clock, OperationalAuditService audit,
            @Value("${sgdts.auth.recovery.from:}") String sender, @Value("${sgdts.auth.recovery.page:}") String page,
            @Value("${sgdts.auth.recovery.brevo-api-key:}") String brevoKey) {
        this.accounts = accounts;
        this.sessions = sessions;
        this.encoder = encoder;
        this.mail = mail;
        this.executor = executor;
        this.events = events;
        this.clock = clock;
        this.audit = audit;
        this.sender = sender;
        if (brevoKey.isBlank()) {
            this.brevo = null;
        } else {
            var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
            var factory = new JdkClientHttpRequestFactory(http);
            factory.setReadTimeout(Duration.ofSeconds(10));
            this.brevo = RestClient.builder().baseUrl("https://api.brevo.com")
                    .requestFactory(factory).defaultHeader("api-key", brevoKey.trim()).build();
        }
        this.page = page.isBlank() ? null : URI.create(page);
        if (this.page != null && (!"https".equalsIgnoreCase(this.page.getScheme()) || this.page.getHost() == null
                || this.page.getUserInfo() != null || this.page.getQuery() != null || this.page.getFragment() != null)) {
            throw new IllegalArgumentException("Password recovery page must be an HTTPS URL without credentials, query or fragment");
        }
    }

    public boolean enabled() {
        return page != null && !sender.isBlank() && (brevo != null || mail.getIfAvailable() != null);
    }

    @Transactional
    public void request(String email) {
        if (!enabled()) return;
        var user = accounts.lockByEmail(email.trim()).filter(UserAccount::isActive)
                .filter(account -> account.getRole() == SgdtsRole.BENEFICIARY).orElse(null);
        if (user == null) return;
        var now = LocalDateTime.now(clock);
        if (user.getPasswordResetRequestedAt() != null && user.getPasswordResetRequestedAt().plusMinutes(5).isAfter(now)) return;
        String token = AuthService.newToken();
        user.setPasswordResetHash(AuthService.hash(token));
        user.setPasswordResetRequestedAt(now);
        user.setPasswordResetExpiresAt(now.plusMinutes(30));
        events.publishEvent(new RecoveryMail(user.getEmail(), token, null));
    }

    public void invite(UserAccount user) {
        if (!enabled()) throw new BusinessException("Configure SMTP and the password setup page before sending invitations");
        if (!user.isPendingActivation() || user.isActive() || user.getOfficerId()==null)
            throw new BusinessException("Only pending officer accounts can receive an invitation");
        var now = LocalDateTime.now(clock);
        if (user.getPasswordResetRequestedAt()!=null && user.getPasswordResetRequestedAt().plusMinutes(5).isAfter(now))
            throw new BusinessException("Wait five minutes before sending another invitation");
        String token = AuthService.newToken();
        user.setInvitationRequired(true);
        user.setPasswordResetHash(AuthService.hash(token));
        user.setPasswordResetRequestedAt(now);
        user.setPasswordResetExpiresAt(now.plusHours(24));
        events.publishEvent(new RecoveryMail(user.getEmail(), token, user.getId()));
    }

    @Transactional
    public boolean reset(String token, String newPassword) {
        if (!enabled()) throw invalidToken();
        var user = accounts.lockByResetHash(AuthService.hash(token))
                .filter(account -> account.isActive() && account.getRole()==SgdtsRole.BENEFICIARY
                        || !account.isActive() && account.isPendingActivation() && account.isInvitationRequired()
                            && account.getOfficerId()!=null)
                .orElseThrow(PasswordRecoveryService::invalidToken);
        var now = LocalDateTime.now(clock);
        if (user.getPasswordResetExpiresAt() == null || !user.getPasswordResetExpiresAt().isAfter(now)) throw invalidToken();
        AuthService.validateNewPassword(newPassword);
        boolean invitation = user.isInvitationRequired();
        user.setPasswordHash(encoder.encode(newPassword));
        user.setInvitationRequired(false);
        user.setPasswordResetHash(null);
        user.setPasswordResetExpiresAt(null);
        sessions.revokeAll(user.getId(), now);
        if (invitation) audit.record(null,"OFFICER_INVITATION_ACCEPTED","USER_ACCOUNT",user.getId(),null,null,"SUCCESS",null);
        return invitation;
    }

    @TransactionalEventListener
    public void send(RecoveryMail request) {
        try {
            executor.execute(() -> {
                try {
                    String link = UriComponentsBuilder.fromUri(page).fragment("token=" + request.token()).build().toUriString();
                    var message = new SimpleMailMessage();
                    message.setFrom(sender);
                    message.setTo(request.email());
                    message.setSubject(request.invitation() ? "Set up your SGDTS officer account" : "Reset your SGDTS beneficiary password");
                    message.setText(request.invitation()
                            ? "Set your password using this one-time link within 24 hours. An administrator must then activate your account.\n"+link
                            : "Use this one-time link within 30 minutes to reset your password:\n"+link
                                +"\nIf you did not request a reset, ignore this message.");
                    if (brevo == null) {
                        mail.getObject().send(message);
                    } else {
                        brevo.post().uri("/v3/smtp/email").body(Map.of(
                                "sender", Map.of("email", sender, "name", "SGDTS"),
                                "to", List.of(Map.of("email", request.email())),
                                "subject", message.getSubject(), "textContent", message.getText()))
                                .retrieve().toBodilessEntity();
                    }
                } catch (RuntimeException failure) {
                    log.warn("SGDTS account email could not be delivered");
                    recordDelivery(request,"FAILED");
                    return;
                }
                recordDelivery(request,"SUCCESS");
            });
        } catch (RuntimeException failure) {
            log.warn("SGDTS account email could not be scheduled");
            if (request.invitation()) executorFailure(request);
        }
    }

    private void executorFailure(RecoveryMail request) {
        // The caller's transaction has already committed.
        log.warn("Officer invitation delivery was rejected for account {}",request.accountId());
    }

    private void recordDelivery(RecoveryMail request,String outcome) {
        if (request.invitation()) audit.record(null,"OFFICER_INVITATION_DELIVERY","USER_ACCOUNT",
                request.accountId(),null,null,outcome,null);
    }

    private static BusinessException invalidToken() {
        return new BusinessException("This password reset link is invalid or expired");
    }

    record RecoveryMail(String email, String token, java.util.UUID accountId) {
        boolean invitation() { return accountId!=null; }
        @Override public String toString() { return "RecoveryMail[invitation="+invitation()+"]"; }
    }
}
