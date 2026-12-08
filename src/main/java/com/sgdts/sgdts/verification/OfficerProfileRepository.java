package com.sgdts.sgdts.verification;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface OfficerProfileRepository extends JpaRepository<OfficerProfile, UUID> {
    boolean existsBySupervisorId(UUID supervisorId);
    @org.springframework.data.jpa.repository.Query(value = """
            select p.* from officer_profiles p join user_accounts a on lower(p.officer_id)=lower(a.officer_id)
            where p.active=true and a.active=true
            and ((upper(p.state_code)=upper(:state)
                   and (cast(:district as varchar) is null or upper(p.district_code)=upper(cast(:district as varchar)))
                   and (p.effective_from is null or p.effective_from<=:today)
                   and (p.effective_until is null or p.effective_until>=:today))
                or exists (select x.id from officer_jurisdictions x join analytics_jurisdictions j on j.id=x.district_id
                     where x.account_id=a.id and x.primary_assignment=false and x.role=a.role and j.active=true
                     and upper(j.state_code)=upper(:state) and (cast(:district as varchar) is null or upper(j.district_code)=upper(cast(:district as varchar)))
                     and x.effective_from<=:today and (x.effective_until is null or x.effective_until>=:today)))
            and p.availability='AVAILABLE'
            and (lower(p.display_name) like lower(concat('%',:search,'%'))
                 or lower(p.officer_id) like lower(concat('%',:search,'%')))
            order by p.display_name, p.id
            """, nativeQuery = true)
    List<OfficerProfile> availableProfiles(String state, String district, String search,
            java.time.LocalDate today, org.springframework.data.domain.Pageable pageable);
    Optional<OfficerProfile> findByOfficerIdIgnoreCase(String officerId);
    List<OfficerProfile> findByActiveTrueAndOfficerTypeAndStateCodeIgnoreCaseAndDistrictCodeIgnoreCase(
            OfficerType officerType, String stateCode, String districtCode);
}
