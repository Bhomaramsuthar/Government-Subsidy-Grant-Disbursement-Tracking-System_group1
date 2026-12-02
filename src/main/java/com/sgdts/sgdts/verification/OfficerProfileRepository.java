package com.sgdts.sgdts.verification;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OfficerProfileRepository extends JpaRepository<OfficerProfile, UUID> {
    Optional<OfficerProfile> findByOfficerIdIgnoreCase(String officerId);
    List<OfficerProfile> findByActiveTrueAndOfficerTypeAndStateCodeIgnoreCaseAndDistrictCodeIgnoreCase(
            OfficerType officerType, String stateCode, String districtCode);
}
