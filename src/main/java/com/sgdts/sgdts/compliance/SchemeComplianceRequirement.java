package com.sgdts.sgdts.compliance;
import jakarta.persistence.*;import lombok.*;import java.time.LocalDateTime;import java.util.UUID;
@Entity @Table(name="scheme_compliance_requirements",uniqueConstraints=@UniqueConstraint(name="uk_scheme_compliance_version_key",columnNames={"schemeId","schemeConfigVersion","itemKey"}))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class SchemeComplianceRequirement{
 @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
 @Column(nullable=false) private UUID schemeId;
 @Column(nullable=false) private int schemeConfigVersion;
 @Column(nullable=false,length=80) private String itemKey;
 @Enumerated(EnumType.STRING) @Column(nullable=false,length=60) private ComplianceRequirementType requirementType;
 @Column(nullable=false,length=180) private String title;
 @Column(columnDefinition="TEXT") private String description;
 @Column(columnDefinition="TEXT") private String submissionInstructions;
 @Column(nullable=false) private boolean mandatory;
 @Builder.Default @Column(nullable=false) private boolean active = true;
 @Column(nullable=false) private int dueDaysAfterSubmission;
 @Column(length=500) private String requiredDocumentTypes;
 @Column(length=120) private String stageName;
 @Column(nullable=false,length=100) private String configuredBy;
 @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
 @PrePersist void created(){if(createdAt==null)createdAt=LocalDateTime.now();}
}
