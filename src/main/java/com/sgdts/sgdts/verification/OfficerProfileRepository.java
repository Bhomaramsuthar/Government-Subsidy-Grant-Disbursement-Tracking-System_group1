package com.sgdts.sgdts.verification;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OfficerProfileRepository extends JpaRepository<OfficerProfile, UUID> {
    boolean existsBySupervisorId(UUID supervisorId);
    @org.springframework.data.jpa.repository.Query("""
            select p from OfficerProfile p join UserAccount a on lower(p.officerId)=lower(a.officerId)
            where p.active=true and a.active=true
            and ((upper(p.stateCode)=upper(:state)
                   and (cast(:district as String) is null or upper(p.districtCode)=upper(cast(:district as String)))
                   and (p.effectiveFrom is null or p.effectiveFrom<=:today)
                   and (p.effectiveUntil is null or p.effectiveUntil>=:today))
                or exists (select x.id from OfficerJurisdiction x join AnalyticsJurisdiction j on j.id=x.districtId
                     where x.accountId=a.id and x.primaryAssignment=false and x.role=cast(a.role as String) and j.active=true
                     and upper(j.stateCode)=upper(:state) and (cast(:district as String) is null or upper(j.districtCode)=upper(cast(:district as String)))
                     and x.effectiveFrom<=:today and (x.effectiveUntil is null or x.effectiveUntil>=:today)))
            and p.availability=com.sgdts.sgdts.verification.OfficerAvailability.AVAILABLE
            and (lower(p.displayName) like lower(concat('%',:search,'%'))
                 or lower(p.officerId) like lower(concat('%',:search,'%')))
            order by p.displayName, p.id
            """)
    List<OfficerProfile> availableProfiles(String state, String district, String search,
            java.time.LocalDate today, org.springframework.data.domain.Pageable pageable);
    Optional<OfficerProfile> findByOfficerIdIgnoreCase(String officerId);
    List<OfficerProfile> findByActiveTrueAndOfficerTypeAndStateCodeIgnoreCaseAndDistrictCodeIgnoreCase(
            OfficerType officerType, String stateCode, String districtCode);
}
