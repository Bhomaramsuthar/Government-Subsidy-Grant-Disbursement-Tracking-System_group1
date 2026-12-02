package com.sgdts.sgdts.documents;

import java.time.LocalDateTime;
import java.util.UUID;

public record ApplicationDocumentResponse(UUID id,UUID documentGroupId,UUID applicationId,String documentType,
        String fileName,String contentType,long fileSize,String sha256,int versionNumber,boolean currentVersion,
        DocumentReviewStatus reviewStatus,String reviewedBy,LocalDateTime reviewedAt,String rejectionReason,String notes,LocalDateTime uploadedAt,boolean replaceable) {
    public ApplicationDocumentResponse forBeneficiary(boolean ownUpload) {
        boolean canReplace = ownUpload && currentVersion && reviewStatus != DocumentReviewStatus.VERIFIED;
        return new ApplicationDocumentResponse(id, documentGroupId, applicationId, documentType, fileName, contentType,
                fileSize, null, versionNumber, currentVersion, reviewStatus, null, reviewedAt,
                rejectionReason, ownUpload ? notes : null, uploadedAt, canReplace);
    }

    public static ApplicationDocumentResponse from(ApplicationDocument document) {
        return new ApplicationDocumentResponse(document.getId(), document.getDocumentGroupId(), document.getApplicationId(),
                document.getDocumentType(), document.getFileName(), document.getContentType(), document.getFileSize(),
                document.getSha256(), document.getVersionNumber(), document.isCurrentVersion(), document.getReviewStatus(),
                document.getReviewedBy(), document.getReviewedAt(), document.getRejectionReason(), document.getNotes(),
                document.getUploadedAt(), false);
    }

    public static ApplicationDocumentResponse from(DocumentMetadata document) {
        return new ApplicationDocumentResponse(document.getId(),document.getDocumentGroupId(),document.getApplicationId(),document.getDocumentType(),document.getFileName(),document.getContentType(),document.getFileSize(),document.getSha256(),document.getVersionNumber(),document.isCurrentVersion(),document.getReviewStatus(),document.getReviewedBy(),document.getReviewedAt(),document.getRejectionReason(),document.getNotes(),document.getUploadedAt(),false);
    }
}
