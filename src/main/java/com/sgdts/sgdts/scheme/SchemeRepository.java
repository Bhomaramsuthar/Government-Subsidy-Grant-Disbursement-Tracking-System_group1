package com.sgdts.sgdts.scheme;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.UUID;

@Repository
public interface SchemeRepository extends JpaRepository<Scheme, UUID> {
    @org.springframework.data.jpa.repository.Modifying(clearAutomatically=true,flushAutomatically=true)
    @org.springframework.data.jpa.repository.Query("update Scheme s set s.configVersion=s.configVersion+1, s.updatedAt=CURRENT_TIMESTAMP where s.id=:id")
    int bumpComplianceConfigurationVersion(@org.springframework.data.repository.query.Param("id") UUID id);

    Page<Scheme> findByStatus(SchemeStatus status, Pageable pageable);
}
