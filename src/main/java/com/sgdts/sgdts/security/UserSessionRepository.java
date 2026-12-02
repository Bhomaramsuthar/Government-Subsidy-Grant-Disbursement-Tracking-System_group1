package com.sgdts.sgdts.security;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
public interface UserSessionRepository extends JpaRepository<UserSession, UUID> {
    Optional<UserSession> findByTokenHashAndRevokedAtIsNull(String tokenHash);

    @org.springframework.data.jpa.repository.Modifying
    @org.springframework.data.jpa.repository.Query("update UserSession s set s.revokedAt = :now where s.userId = :userId and s.revokedAt is null")
    void revokeAll(UUID userId, java.time.LocalDateTime now);
}
