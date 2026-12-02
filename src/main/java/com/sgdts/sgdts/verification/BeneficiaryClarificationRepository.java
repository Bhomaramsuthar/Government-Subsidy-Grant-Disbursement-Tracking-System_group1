package com.sgdts.sgdts.verification;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BeneficiaryClarificationRepository extends JpaRepository<BeneficiaryClarification, UUID> {
    List<BeneficiaryClarification> findByApplicationIdOrderByRequestedAtDesc(UUID applicationId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from BeneficiaryClarification r where r.id = :id and r.applicationId = :applicationId")
    Optional<BeneficiaryClarification> findForResponse(UUID id, UUID applicationId);

    @Query("""
            select count(distinct r.applicationId) from BeneficiaryClarification r, GrantApplication a, VerificationTask t
            where a.id = r.applicationId and a.beneficiaryId = :id and t.id = r.followupTaskId
              and r.respondedAt is null and (r.dueAt is null or r.dueAt >= :now)
              and t.status in (com.sgdts.sgdts.verification.TaskStatus.PENDING,
                               com.sgdts.sgdts.verification.TaskStatus.ESCALATED)
              and a.status = com.sgdts.sgdts.application.ApplicationStatus.UNDER_VERIFICATION
            """)
    long countAwaitingBeneficiary(UUID id, java.time.LocalDateTime now);
}
