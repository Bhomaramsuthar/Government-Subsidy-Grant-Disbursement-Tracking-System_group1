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

    @org.springframework.data.jpa.repository.Query("""
            select s from Scheme s where s.status = :status
                and (locate(lower(:term), lower(s.name)) > 0
                     or locate(lower(:term), lower(coalesce(s.description, ''))) > 0)
            """)
    Page<Scheme> searchByStatus(SchemeStatus status, String term, Pageable pageable);

    Page<Scheme> findByStatus(SchemeStatus status, Pageable pageable);
}
