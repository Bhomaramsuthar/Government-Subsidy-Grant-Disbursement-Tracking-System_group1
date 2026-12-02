package com.sgdts.sgdts.disbursement;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface SupplementarySanctionRepository extends JpaRepository<SupplementarySanction, UUID> {
    java.util.List<SupplementarySanction> findByPlanId(UUID planId);
}
