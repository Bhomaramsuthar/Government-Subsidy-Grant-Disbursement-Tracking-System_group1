package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name="district_review_decisions", indexes=@Index(name="idx_district_review_app",columnList="applicationId,recordedAt"))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class DistrictReviewDecision {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false) private UUID taskId;
    @Column(nullable=false) private UUID applicationId;
    @Column(nullable=false) private UUID reportId;
    @Column(nullable=false,length=100) private String reviewerOfficerId;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=50) private DistrictAction action;
    @Column(nullable=false,columnDefinition="TEXT") private String reason;
    @Column(nullable=false) private LocalDateTime recordedAt;
    @PrePersist void recorded(){recordedAt=LocalDateTime.now();}
}
