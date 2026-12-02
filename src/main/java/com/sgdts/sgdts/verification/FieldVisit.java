package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name="verification_field_visits", indexes=@Index(name="idx_field_visit_task", columnList="taskId,scheduledAt"))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class FieldVisit {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false) private UUID taskId;
    @Column(nullable=false) private UUID applicationId;
    @Column(nullable=false,length=100) private String officerId;
    @Column(nullable=false) private LocalDateTime scheduledAt;
    @Column(nullable=false,length=500) private String location;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=30) @Builder.Default private VisitStatus status=VisitStatus.SCHEDULED;
    @Column(columnDefinition="TEXT") private String observations;
    @Column(nullable=false) @Builder.Default private boolean beneficiaryAvailable=false;
    @Column(nullable=false) @Builder.Default private boolean documentsPhysicallyVerified=false;
    @Column(columnDefinition="TEXT") private String evidenceReferences;
    @Column(columnDefinition="TEXT") private String followUpRequirements;
    private LocalDateTime recordedAt;
    @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
    @PrePersist void created(){createdAt=LocalDateTime.now();}
}
