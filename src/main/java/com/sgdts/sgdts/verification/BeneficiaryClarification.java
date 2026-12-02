package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "beneficiary_clarifications")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BeneficiaryClarification {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Column(nullable = false)
    private UUID applicationId;
    @Column(nullable = false, unique = true)
    private UUID requestingTaskId;
    @Column(nullable = false)
    private UUID followupTaskId;
    @Column(nullable = false, length = 60)
    private String action;
    @Column(nullable = false, length = 2000)
    private String instructions;
    @Column(nullable = false)
    private LocalDateTime requestedAt;
    private LocalDateTime dueAt;
    @Column(length = 4000)
    private String response;
    private UUID evidenceDocumentId;
    private LocalDateTime respondedAt;
}
