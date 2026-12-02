package com.sgdts.sgdts.verification;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;
@Entity @Table(name="verification_evidence",indexes=@Index(name="idx_verification_evidence_task",columnList="taskId,uploadedAt"))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class VerificationEvidence {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false) private UUID taskId;
    @Column(nullable=false) private UUID applicationId;
    @Column(nullable=false,length=100) private String officerId;
    @Column(nullable=false,length=120) private String evidenceType;
    @Column(nullable=false,length=255) private String fileName;
    @Column(nullable=false,length=120) private String contentType;
    @Column(nullable=false) private long fileSize;
    @Column(columnDefinition="bytea",nullable=false) private byte[] content;
    @Column(columnDefinition="TEXT") private String notes;
    @Column(nullable=false,updatable=false) private LocalDateTime uploadedAt;
    @PrePersist void uploaded(){uploadedAt=LocalDateTime.now();}
}
