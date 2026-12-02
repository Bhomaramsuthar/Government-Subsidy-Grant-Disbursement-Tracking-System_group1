package com.sgdts.sgdts.beneficiary;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "beneficiary_support_tickets")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SupportTicket {
    @Id @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;
    @Version
    private long version;
    @Column(nullable = false)
    private UUID beneficiaryId;
    private UUID applicationId;
    private UUID evidenceDocumentId;
    @Column(nullable = false, length = 160)
    private String subject;
    @Column(nullable = false, length = 4000)
    private String description;
    @Column(length = 4000)
    private String reply;
    @Column(nullable = false)
    private LocalDateTime openedAt;
    private LocalDateTime resolvedAt;
}
