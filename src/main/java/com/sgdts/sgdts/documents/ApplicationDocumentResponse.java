package com.sgdts.sgdts.documents;

import java.time.LocalDateTime;
import java.util.UUID;

public record ApplicationDocumentResponse(UUID id,UUID documentGroupId,UUID applicationId,String documentType,
        String fileName,String contentType,long fileSize,String sha256,int versionNumber,boolean currentVersion,
        DocumentReviewStatus reviewStatus,String reviewedBy,LocalDateTime reviewedAt,String rejectionReason,String notes,LocalDateTime uploadedAt) {
    public static ApplicationDocumentResponse from(ApplicationDocument document) {
        return new ApplicationDocumentResponse(document.getId(),document.getDocumentGroupId(),document.getApplicationId(),document.getDocumentType(),document.getFileName(),document.getContentType(),document.getFileSize(),document.getSha256(),document.getVersionNumber(),document.isCurrentVersion(),document.getReviewStatus(),document.getReviewedBy(),document.getReviewedAt(),document.getRejectionReason(),document.getNotes(),document.getUploadedAt());
    }
}
