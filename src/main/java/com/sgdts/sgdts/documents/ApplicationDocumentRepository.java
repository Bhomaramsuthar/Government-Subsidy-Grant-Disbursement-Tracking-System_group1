package com.sgdts.sgdts.documents;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;

public interface ApplicationDocumentRepository extends JpaRepository<ApplicationDocument, UUID> {
    List<ApplicationDocument> findByApplicationIdOrderByUploadedAtDesc(UUID applicationId);
    List<ApplicationDocument> findByDocumentGroupIdOrderByVersionNumberDesc(UUID groupId);
    List<ApplicationDocument> findByApplicationIdAndCurrentVersionTrueOrderByUploadedAtDesc(UUID applicationId);
    java.util.Optional<ApplicationDocument> findByIdAndApplicationId(UUID id,UUID applicationId);
    java.util.Optional<ApplicationDocument> findByDocumentGroupIdAndCurrentVersionTrue(UUID groupId);
}
