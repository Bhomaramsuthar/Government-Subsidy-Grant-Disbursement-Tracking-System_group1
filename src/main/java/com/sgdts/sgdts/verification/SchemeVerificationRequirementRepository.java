package com.sgdts.sgdts.verification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface SchemeVerificationRequirementRepository extends JpaRepository<SchemeVerificationRequirement,UUID>{List<SchemeVerificationRequirement> findBySchemeIdOrderByRequirementName(UUID schemeId);Optional<SchemeVerificationRequirement> findBySchemeIdAndItemKey(UUID schemeId,String itemKey);}
