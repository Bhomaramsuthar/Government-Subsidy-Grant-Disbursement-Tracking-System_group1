package com.sgdts.sgdts.compliance;
import org.springframework.data.jpa.repository.JpaRepository;import java.util.List;import java.util.UUID;
public interface SchemeComplianceRequirementRepository extends JpaRepository<SchemeComplianceRequirement,UUID>{List<SchemeComplianceRequirement> findBySchemeIdAndSchemeConfigVersionOrderByTitle(UUID schemeId,int schemeConfigVersion);List<SchemeComplianceRequirement> findBySchemeIdAndSchemeConfigVersionAndStageNameIgnoreCase(UUID schemeId,int version,String stageName);}
