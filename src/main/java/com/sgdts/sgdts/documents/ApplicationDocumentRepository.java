package com.sgdts.sgdts.documents;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ApplicationDocumentRepository extends JpaRepository<ApplicationDocument, UUID> {
    List<DocumentMetadata> findByApplicationIdOrderByUploadedAtDesc(UUID applicationId);
    List<DocumentMetadata> findByApplicationIdAndDocumentGroupIdOrderByVersionNumberDesc(UUID applicationId, UUID groupId);
    java.util.Optional<DocumentMetadata> findProjectedByIdAndApplicationId(UUID id, UUID applicationId);
    List<ApplicationDocument> findByApplicationIdAndCurrentVersionTrueOrderByUploadedAtDesc(UUID applicationId);
    java.util.Optional<ApplicationDocument> findByIdAndApplicationId(UUID id,UUID applicationId);
    java.util.Optional<ApplicationDocument> findByDocumentGroupIdAndCurrentVersionTrue(UUID groupId);
}
