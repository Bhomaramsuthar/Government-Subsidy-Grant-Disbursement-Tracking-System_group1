package com.sgdts.sgdts.verification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface VerificationEvidenceRepository extends JpaRepository<VerificationEvidence,UUID>{List<VerificationEvidence> findByTaskIdOrderByUploadedAtDesc(UUID taskId);Optional<VerificationEvidence> findByIdAndTaskId(UUID id,UUID taskId);}
