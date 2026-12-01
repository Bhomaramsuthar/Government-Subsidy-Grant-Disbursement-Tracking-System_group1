package com.sgdts.sgdts.disbursement;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "supplementary_sanctions")
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class SupplementarySanction {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Column(nullable = false) private UUID planId;
    @Column(nullable = false, precision = 19, scale = 2) private BigDecimal amount;
    @Column(nullable = false, unique = true) private String sanctionReference;
    @Column(nullable = false, columnDefinition = "TEXT") private String reason;
    @Column(nullable = false) private String approvedBy;
    @Column(nullable = false, updatable = false) private LocalDateTime createdAt;
    @PrePersist void onCreate() { if (createdAt == null) createdAt = LocalDateTime.now(); }
}
