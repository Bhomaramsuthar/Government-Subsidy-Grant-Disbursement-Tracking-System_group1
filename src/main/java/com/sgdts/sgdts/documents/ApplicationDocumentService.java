package com.sgdts.sgdts.documents;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.NotFoundException;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
@Transactional
public class ApplicationDocumentService {
    private static final long MAX_FILE_SIZE = 10L * 1024 * 1024;
    private final ApplicationDocumentRepository documentRepository;
    private final ApplicationRepository applicationRepository;

    public ApplicationDocumentResponse upload(UUID applicationId, UUID beneficiaryId, String documentType,
                                               String notes, MultipartFile file) {
        GrantApplication application = applicationRepository.findById(applicationId)
                .orElseThrow(() -> new NotFoundException("Application", applicationId));
        if (!application.getBeneficiaryId().equals(beneficiaryId))
            throw new BusinessException("The selected beneficiary does not own this application");
        if (file == null || file.isEmpty()) throw new BusinessException("Choose a document to upload");
        if (file.getSize() > MAX_FILE_SIZE) throw new BusinessException("Files must be 10 MB or smaller");
        String originalName = file.getOriginalFilename() == null ? "supporting-document" : file.getOriginalFilename();
        String normalizedName = originalName.replace('\\', '/');
        String name = normalizedName.substring(normalizedName.lastIndexOf('/') + 1);
        if (name.isBlank()) name = "supporting-document";
        if (name.length() > 255) name = name.substring(name.length() - 255);
        String type = file.getContentType() == null ? "application/octet-stream" : file.getContentType();
        if (!List.of("application/pdf", "image/jpeg", "image/png", "image/gif", "image/webp", "text/plain",
                "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                .contains(type)) throw new BusinessException("Upload a JPG, PNG, PDF, TXT, DOC, or DOCX file");
        try {
            ApplicationDocument saved = documentRepository.save(ApplicationDocument.builder()
                    .applicationId(applicationId).beneficiaryId(beneficiaryId)
                    .documentType(documentType == null || documentType.isBlank() ? "Supporting document" : documentType.trim())
                    .fileName(name).contentType(type).fileSize(file.getSize()).content(file.getBytes()).notes(notes).build());
            return ApplicationDocumentResponse.from(saved);
        } catch (IOException e) {
            throw new BusinessException("Could not read the uploaded document");
        }
    }

    @Transactional(readOnly = true)
    public List<ApplicationDocumentResponse> list(UUID applicationId) {
        if (!applicationRepository.existsById(applicationId)) throw new NotFoundException("Application", applicationId);
        return documentRepository.findByApplicationIdOrderByUploadedAtDesc(applicationId).stream()
                .map(ApplicationDocumentResponse::from).toList();
    }

    @Transactional(readOnly = true)
    public ApplicationDocument get(UUID applicationId, UUID documentId) {
        ApplicationDocument doc = documentRepository.findById(documentId)
                .orElseThrow(() -> new NotFoundException("ApplicationDocument", documentId));
        if (!doc.getApplicationId().equals(applicationId)) throw new NotFoundException("ApplicationDocument", documentId);
        return doc;
    }
}
