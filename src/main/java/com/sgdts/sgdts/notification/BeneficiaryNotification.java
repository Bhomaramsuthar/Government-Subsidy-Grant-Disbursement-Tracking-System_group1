package com.sgdts.sgdts.notification;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;
@Entity @Table(name="beneficiary_notifications") @Data @Builder @NoArgsConstructor @AllArgsConstructor
public class BeneficiaryNotification {
 @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
 @Column(nullable=false) private UUID applicationId;
 @Column(nullable=false) private UUID beneficiaryId;
 @Column(nullable=false) private String recipientPhone;
 @Column(nullable=false) private String templateCode;
 @Column(nullable=false,columnDefinition="TEXT") private String messageBody;
 @Enumerated(EnumType.STRING) @Column(nullable=false) private NotificationStatus status;
 @Column(nullable=false) private LocalDateTime createdAt;
 private LocalDateTime sentAt;
 private String providerReference;
 private String failureReason;
 @PrePersist void prePersist(){if(createdAt==null)createdAt=LocalDateTime.now();if(status==null)status=NotificationStatus.QUEUED;}
}
