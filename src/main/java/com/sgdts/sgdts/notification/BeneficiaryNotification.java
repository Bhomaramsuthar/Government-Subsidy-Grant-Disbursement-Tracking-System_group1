package com.sgdts.sgdts.notification;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;
@Entity @Table(name="beneficiary_notifications", indexes = {
 @Index(name="idx_beneficiary_inbox",columnList="beneficiaryId,createdAt"),
 @Index(name="idx_account_inbox",columnList="recipientAccountId,createdAt"),
 @Index(name="idx_beneficiary_unread",columnList="beneficiaryId,readAt")
}) @Data @Builder @NoArgsConstructor @AllArgsConstructor
public class BeneficiaryNotification {
 @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
 private UUID applicationId;
 private UUID beneficiaryId;
 private String recipientPhone;
 private UUID recipientAccountId;
 private UUID resourceId;
 private String resourceType;
 @Column(unique=true, length=160) private String eventKey;
 @Column(nullable=false) private String templateCode;
 @Column(nullable=false,columnDefinition="TEXT") private String messageBody;
 @Enumerated(EnumType.STRING) @Column(nullable=false) private NotificationStatus status;
 @Column(nullable=false) private LocalDateTime createdAt;
 private LocalDateTime sentAt;
 private LocalDateTime readAt;
 private String providerReference;
 private String failureReason;
 @PrePersist void prePersist(){if(createdAt==null)createdAt=LocalDateTime.now();if(status==null)status=NotificationStatus.QUEUED;}
}
