package com.sgdts.sgdts.verification;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;
@Entity @Table(name="scheme_verification_requirements",uniqueConstraints=@UniqueConstraint(name="uk_scheme_verification_requirement",columnNames={"schemeId","itemKey"}))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class SchemeVerificationRequirement {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false) private UUID schemeId;
    @Column(nullable=false,length=80) private String itemKey;
    @Column(nullable=false,length=180) private String requirementName;
    @Column(columnDefinition="TEXT") private String description;
    @Column(columnDefinition="TEXT") private String instructions;
    @Column(nullable=false) @Builder.Default private boolean mandatory=true;
    @Column(nullable=false,length=100) private String configuredBy;
    @Column(nullable=false) private LocalDateTime updatedAt;
}
