package com.sgdts.sgdts.audit;
import jakarta.persistence.*;import lombok.*;import java.time.LocalDateTime;import java.util.UUID;
@Entity @Table(name="operational_audit_events",indexes={@Index(name="idx_operational_audit_resource",columnList="resourceType,resourceId,occurredAt"),@Index(name="idx_operational_audit_correlation",columnList="correlationId")})
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class OperationalAuditEvent{
 @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
 @Column(nullable=false,length=100) private String actorId;
 @Column(nullable=false,length=40) private String actorRole;
 @Column(nullable=false,length=80) private String action;
 @Column(nullable=false,length=60) private String resourceType;
 @Column(nullable=false) private UUID resourceId;
 private UUID applicationId;
 @Column(nullable=false,length=100) private String correlationId;
 @Column(nullable=false,length=30) private String outcome;
 @Column(columnDefinition="TEXT") private String reason;
 @Column(columnDefinition="TEXT") private String safeDetails;
 @Column(nullable=false,updatable=false) private LocalDateTime occurredAt;
 @PrePersist void created(){if(occurredAt==null)occurredAt=LocalDateTime.now();}
 @PreUpdate @PreRemove void immutable(){throw new UnsupportedOperationException("Audit history is append-only");}
}
