package com.sgdts.sgdts.security;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity @Table(name="user_sessions", indexes=@Index(name="idx_user_session_token_hash", columnList="tokenHash", unique=true))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class UserSession {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false) private UUID userId;
    @ToString.Exclude @Column(nullable=false, unique=true, length=64) private String tokenHash;
    @Column(nullable=false) private LocalDateTime expiresAt;
    private LocalDateTime revokedAt;
    @Column(nullable=false, updatable=false) private LocalDateTime createdAt;
    @PrePersist void created(){createdAt=LocalDateTime.now();}
}
