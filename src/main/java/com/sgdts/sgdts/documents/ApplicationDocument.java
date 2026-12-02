package com.sgdts.sgdts.documents;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Enumerated;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name = "application_documents")
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ApplicationDocument {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false)
    private UUID applicationId;

    @Column(nullable = false)
    private UUID beneficiaryId;

    @Column(nullable=false) private UUID documentGroupId;
    @Column(nullable=false) private int versionNumber;
    @Column(nullable=false) private boolean currentVersion;

    @Column(nullable = false, length = 120)
    private String documentType;

    @Column(nullable = false, length = 255)
    private String fileName;

    @Column(nullable = false, length = 120)
    private String contentType;

    @Column(nullable = false)
    private long fileSize;

    @Column(nullable=false,length=64) private String sha256;
    @Column(nullable=false,length=100) private String uploadedBy;
    @Enumerated(jakarta.persistence.EnumType.STRING) @Column(nullable=false,length=50)
    @Builder.Default private DocumentReviewStatus reviewStatus=DocumentReviewStatus.UPLOADED;
    private String reviewedBy;
    private LocalDateTime reviewedAt;
    @Column(columnDefinition="TEXT") private String rejectionReason;
    /** Internal provider object key; never returned to a client. */
    @Column(length=500) private String storageKey;

    @Column(columnDefinition = "bytea")
    private byte[] content;

    @Column(columnDefinition = "TEXT")
    private String notes;

    @Column(nullable = false, updatable = false)
    private LocalDateTime uploadedAt;

    @PrePersist
    protected void onCreate() { uploadedAt = LocalDateTime.now(); }
}
