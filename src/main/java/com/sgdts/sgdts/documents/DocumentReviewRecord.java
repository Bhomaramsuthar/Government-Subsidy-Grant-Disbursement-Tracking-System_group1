package com.sgdts.sgdts.documents;
import jakarta.persistence.*;import lombok.*;import java.time.LocalDateTime;import java.util.UUID;
@Entity @Table(name="document_review_history",indexes=@Index(name="idx_doc_review_document",columnList="documentId,recordedAt"))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class DocumentReviewRecord {
 @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
 @Column(nullable=false) private UUID documentId;
 @Column(nullable=false) private UUID applicationId;
 @Column(nullable=false) private int documentVersion;
 @Column(nullable=false,length=100) private String actorId;
 @Column(nullable=false,length=40) private String actorRole;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=40) private DocumentReviewStatus status;
 @Column(nullable=false,columnDefinition="TEXT") private String reason;
 @Column(nullable=false,updatable=false) private LocalDateTime recordedAt;
 @PrePersist void created(){if(recordedAt==null)recordedAt=LocalDateTime.now();}
}
