package com.sgdts.sgdts.verification;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface VerificationWorkflowRepository extends JpaRepository<VerificationWorkflow, UUID> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select w from VerificationWorkflow w where w.applicationId=:applicationId")
    Optional<VerificationWorkflow> lockByApplicationId(UUID applicationId);
    Optional<VerificationWorkflow> findByApplicationId(UUID applicationId);
}
