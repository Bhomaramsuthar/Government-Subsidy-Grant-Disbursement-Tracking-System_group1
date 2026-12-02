package com.sgdts.sgdts.security;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name="user_accounts", indexes=@Index(name="idx_user_account_email", columnList="email", unique=true))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class UserAccount {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false, unique=true, length=254) private String email;
    @Column(nullable=false, length=100) private String passwordHash;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=40) private SgdtsRole role;
    @Column(length=100) private String officerId;
    private UUID beneficiaryId;
    @Column(nullable=false) @Builder.Default private boolean active=true;
    @Column(nullable=false, updatable=false) private LocalDateTime createdAt;
    @Column(nullable=false) private LocalDateTime updatedAt;
    @PrePersist void created(){var now=LocalDateTime.now();createdAt=now;updatedAt=now;email=email.trim().toLowerCase();}
    @PreUpdate void updated(){updatedAt=LocalDateTime.now();email=email.trim().toLowerCase();}
}
