package com.sgdts.sgdts.documents;

import java.time.LocalDateTime;
import java.util.UUID;

public record ApplicationDocumentResponse(UUID id, UUID applicationId, String documentType,
        String fileName, String contentType, long fileSize, String notes, LocalDateTime uploadedAt) {
    public static ApplicationDocumentResponse from(ApplicationDocument document) {
        return new ApplicationDocumentResponse(document.getId(), document.getApplicationId(),
                document.getDocumentType(), document.getFileName(), document.getContentType(),
                document.getFileSize(), document.getNotes(), document.getUploadedAt());
    }
}
