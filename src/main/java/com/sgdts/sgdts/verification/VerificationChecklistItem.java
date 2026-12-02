package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name="verification_checklist_items", uniqueConstraints=@UniqueConstraint(name="uk_checklist_task_key",columnNames={"taskId","itemKey"}))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class VerificationChecklistItem {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false) private UUID taskId;
    @Column(nullable=false,length=80) private String itemKey;
    @Column(nullable=false,length=180) private String requirementName;
    @Column(columnDefinition="TEXT") private String description;
    @Column(columnDefinition="TEXT") private String instructions;
    @Column(nullable=false) @Builder.Default private boolean mandatory=true;
    @Enumerated(EnumType.STRING) @Column(length=30) private ChecklistResult result;
    @Column(columnDefinition="TEXT") private String officerRemarks;
    @Column(length=500) private String evidenceReference;
    private LocalDateTime verifiedAt;
    @Column(nullable=false,length=100) private String updatedBy;
    @Column(nullable=false) private LocalDateTime updatedAt;
}
