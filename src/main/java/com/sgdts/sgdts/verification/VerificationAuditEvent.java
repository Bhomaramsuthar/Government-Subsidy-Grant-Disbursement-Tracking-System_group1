package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name="verification_audit_events", indexes={@Index(name="idx_verification_audit_task",columnList="taskId,occurredAt"),@Index(name="idx_verification_audit_app",columnList="applicationId,occurredAt")})
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class VerificationAuditEvent {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false) private UUID taskId;
    @Column(nullable=false) private UUID applicationId;
    @Column(nullable=false,length=100) private String actorId;
    @Column(nullable=false,length=40) private String actorRole;
    @Column(nullable=false,length=60) private String action;
    @Column(length=40) private String resourceType;
    private UUID resourceId;
    @Column(columnDefinition="TEXT") private String reason;
    @Column(columnDefinition="TEXT") private String outcome;
    @Column(nullable=false,updatable=false) private LocalDateTime occurredAt;
    @PrePersist void occurred(){occurredAt=LocalDateTime.now();}
}
