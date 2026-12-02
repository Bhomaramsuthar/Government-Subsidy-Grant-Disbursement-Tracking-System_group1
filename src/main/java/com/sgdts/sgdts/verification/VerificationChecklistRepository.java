package com.sgdts.sgdts.verification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface VerificationChecklistRepository extends JpaRepository<VerificationChecklistItem,UUID>{ List<VerificationChecklistItem> findByTaskIdOrderByRequirementName(UUID taskId); Optional<VerificationChecklistItem> findByTaskIdAndItemKey(UUID taskId,String itemKey); }
