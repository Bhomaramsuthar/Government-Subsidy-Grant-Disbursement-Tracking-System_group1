package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name="verification_reports", uniqueConstraints=@UniqueConstraint(name="uk_verification_report_version",columnNames={"taskId","reportVersion"}), indexes=@Index(name="idx_verification_report_app",columnList="applicationId,submittedAt"))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class VerificationReport {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false) private UUID taskId;
    @Column(nullable=false) private UUID applicationId;
    @Column(nullable=false) private UUID beneficiaryId;
    @Column(nullable=false) private int reportVersion;
    @Column(nullable=false,length=100) private String submittedBy;
    @Enumerated(EnumType.STRING) @Column(nullable=false,length=40) private VerificationReportOutcome outcome;
    @Column(nullable=false,columnDefinition="TEXT") private String findings;
    @Column(columnDefinition="TEXT") private String observations;
    @Column(columnDefinition="TEXT") private String documentVerificationResults;
    @Column(columnDefinition="TEXT") private String evidenceReferences;
    @Column(columnDefinition="TEXT") private String recommendation;
    @Column(columnDefinition="TEXT") private String additionalInformationRequired;
    @Column(nullable=false) private boolean officerDeclaration;
    @Column(nullable=false,updatable=false) private LocalDateTime submittedAt;
    @PrePersist void submitted(){submittedAt=LocalDateTime.now();}
}
