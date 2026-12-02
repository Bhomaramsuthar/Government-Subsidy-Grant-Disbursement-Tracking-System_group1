package com.sgdts.sgdts.documents;

import java.time.LocalDateTime;
import java.util.UUID;

/** Closed projection so metadata queries exclude the file bytes and provider key. */
public interface DocumentMetadata {
    UUID getId();
    UUID getApplicationId();
    UUID getDocumentGroupId();
    String getDocumentType();
    String getFileName();
    String getContentType();
    long getFileSize();
    String getSha256();
    int getVersionNumber();
    boolean isCurrentVersion();
    String getUploadedBy();
    DocumentReviewStatus getReviewStatus();
    String getReviewedBy();
    LocalDateTime getReviewedAt();
    String getRejectionReason();
    String getNotes();
    LocalDateTime getUploadedAt();
}
