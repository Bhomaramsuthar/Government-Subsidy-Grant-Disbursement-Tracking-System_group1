package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "sanction_orders")
@Getter @Builder @NoArgsConstructor @AllArgsConstructor
public class SanctionOrder {
    @Id @GeneratedValue(strategy = GenerationType.UUID) private UUID id;
    @Version private Long version;
    @Column(nullable=false, unique=true, updatable=false) private UUID applicationId;
    @Column(nullable=false, unique=true, updatable=false) private UUID taskId;
    @Column(nullable=false, unique=true, updatable=false) private String orderReference;
    @Column(nullable=false, updatable=false) private String applicationReference;
    @Column(nullable=false, updatable=false) private String beneficiaryName;
    @Column(nullable=false, updatable=false) private String schemeName;
    @Column(nullable=false, updatable=false, precision=19, scale=2) private BigDecimal sanctionedAmount;
    @Column(nullable=false, updatable=false) private String sanctionedBy;
    @Column(nullable=false, updatable=false) private LocalDateTime sanctionedAt;
    @Column(nullable=false, updatable=false, columnDefinition="TEXT") private String remarks;
    @Column(nullable=false, updatable=false) private String decision;
    @Column(nullable=false, updatable=false) private String resultingStatus;
    @Column(updatable=false) private String recordedBy;
    @Column(updatable=false) private LocalDateTime recordedAt;
    @Column(nullable=false,updatable=false) private boolean existingPlan;
    @Column private String validatedBy;
    @Column private LocalDateTime validatedAt;

    void validate(String officer, LocalDateTime at) {
        if (validatedAt != null) throw new com.sgdts.sgdts.common.ConflictException("This order has already been validated");
        validatedBy = officer;
        validatedAt = at;
    }
}
