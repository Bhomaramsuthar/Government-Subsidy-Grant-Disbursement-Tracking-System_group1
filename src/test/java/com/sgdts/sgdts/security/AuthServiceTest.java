package com.sgdts.sgdts.security;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {
    @Mock UserAccountRepository users;
    @Mock UserSessionRepository sessions;
    @Mock PasswordEncoder encoder;
    @InjectMocks AuthService auth;

    @Test void loginCreatesHashedSessionAndReturnsTrustedAccountRole() {
        UserAccount user=UserAccount.builder().id(java.util.UUID.randomUUID()).email("officer@example.gov")
                .passwordHash("bcrypt-hash").role(SgdtsRole.DISTRICT_OFFICER).officerId("DISTRICT-1").active(true).build();
        when(users.findByEmailIgnoreCase("officer@example.gov")).thenReturn(Optional.of(user));
        when(encoder.matches("correct-password","bcrypt-hash")).thenReturn(true);
        when(sessions.save(any(UserSession.class))).thenAnswer(invocation->invocation.getArgument(0));

        AuthService.LoginResponse response=auth.login(new AuthService.LoginRequest("officer@example.gov","correct-password"));

        assertNotNull(response.accessToken());
        assertNotEquals("bcrypt-hash",response.accessToken());
        assertEquals(SgdtsRole.DISTRICT_OFFICER,response.user().role());
        assertEquals("DISTRICT-1",response.user().officerId());
        verify(sessions).save(argThat(session->session.getTokenHash().length()==64
                && !session.getTokenHash().equals(response.accessToken())
                && session.getExpiresAt().isAfter(java.time.LocalDateTime.now())));
    }

    @Test void inactiveAccountCannotLogin() {
        UserAccount user=UserAccount.builder().email("disabled@example.gov").passwordHash("hash").role(SgdtsRole.AUDITOR).active(false).build();
        when(users.findByEmailIgnoreCase("disabled@example.gov")).thenReturn(Optional.of(user));
        assertThrows(RuntimeException.class,()->auth.login(new AuthService.LoginRequest("disabled@example.gov","password")));
        verifyNoInteractions(sessions);
    }
}
