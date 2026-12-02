package com.sgdts.sgdts.documents;
import org.springframework.data.jpa.repository.JpaRepository;import java.util.List;import java.util.UUID;
public interface DocumentReviewRecordRepository extends JpaRepository<DocumentReviewRecord,UUID>{List<DocumentReviewRecord> findByDocumentIdOrderByRecordedAtDesc(UUID documentId);}
