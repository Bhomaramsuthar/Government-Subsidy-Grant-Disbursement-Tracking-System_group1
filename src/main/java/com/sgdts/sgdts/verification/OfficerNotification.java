package com.sgdts.sgdts.verification;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
import java.util.UUID;

@Entity
@Table(name="officer_notifications", indexes=@Index(name="idx_officer_notification_inbox",columnList="officerId,createdAt"))
@Data @Builder @NoArgsConstructor @AllArgsConstructor
public class OfficerNotification {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(nullable=false,length=100) private String officerId;
    @Column(nullable=false,length=80) private String eventType;
    @Column(nullable=false,length=240) private String message;
    @Column(nullable=false) private UUID applicationId;
    @Column(nullable=false) private UUID taskId;
    @Column(nullable=false) @Builder.Default private boolean read=false;
    private LocalDateTime readAt;
    @Column(nullable=false,updatable=false) private LocalDateTime createdAt;
    @PrePersist void created(){createdAt=LocalDateTime.now();}
}
