package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.UUID;

/** Persisted operational identity and jurisdiction for a verification officer. */
@Entity
@Table(name = "officer_profiles", indexes = {
        @Index(name = "idx_officer_jurisdiction", columnList = "stateCode,districtCode,blockCode"),
        @Index(name = "idx_officer_active_type", columnList = "active,officerType")
})
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class OfficerProfile {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String officerId;

    @Column(nullable = false, length = 160)
    private String displayName;

    @Enumerated(EnumType.STRING) @Column(nullable = false, length = 40)
    private OfficerType officerType;

    @Column(nullable = false, length = 3)
    private String stateCode;

    @Column(nullable = false, length = 8)
    private String districtCode;

    @Column(length = 12)
    private String blockCode;

    @Column(nullable = false)
    @Builder.Default private boolean active = true;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    @org.hibernate.annotations.ColumnDefault("'AVAILABLE'")
    @Builder.Default private OfficerAvailability availability = OfficerAvailability.AVAILABLE;

    @Column(length = 32) private String mobile;
    @Column(length = 120) private String designation;
    @Column(length = 120) private String department;
    private UUID supervisorId;
    private LocalDate effectiveFrom;
    private LocalDate effectiveUntil;

    public boolean acceptsAssignments(LocalDate date) {
        return active && availability == OfficerAvailability.AVAILABLE
                && (effectiveFrom == null || !effectiveFrom.isAfter(date))
                && (effectiveUntil == null || !effectiveUntil.isBefore(date));
    }

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(nullable = false)
    private LocalDateTime updatedAt;

    @PrePersist void onCreate() { LocalDateTime now = LocalDateTime.now(); createdAt = now; updatedAt = now; }
    @PreUpdate void onUpdate() { updatedAt = LocalDateTime.now(); }
}
