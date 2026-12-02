package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.time.*;
import java.util.UUID;

@Entity @Table(name="officer_jurisdictions")
@Getter @Setter @NoArgsConstructor
public class OfficerJurisdiction {
    @Id private UUID id;
    @Column(nullable=false) private UUID accountId;
    @Column(nullable=false) private UUID districtId;
    private UUID localityId;
    @Column(nullable=false,length=40) private String role;
    @Column(nullable=false) private UUID assignedBy;
    @Column(nullable=false,length=500) private String reason;
    @Column(nullable=false) private LocalDate effectiveFrom;
    private LocalDate effectiveUntil;
    @org.hibernate.annotations.ColumnDefault("false")
    @Column(nullable=false) private boolean primaryAssignment;
    private LocalDateTime supersededAt;
    @Column(nullable=false) private LocalDateTime createdAt;
}
