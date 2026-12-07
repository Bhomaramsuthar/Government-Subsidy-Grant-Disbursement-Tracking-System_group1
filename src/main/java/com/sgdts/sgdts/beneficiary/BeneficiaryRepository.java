package com.sgdts.sgdts.beneficiary;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.UUID;

@Repository
public interface BeneficiaryRepository extends JpaRepository<Beneficiary, UUID> {

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select b from Beneficiary b where b.id = :id")
    Optional<Beneficiary> findForUpdate(UUID id);

    Optional<Beneficiary> findByEmail(String email);

    boolean existsByAadhaarFingerprint(String aadhaarFingerprint);

    Page<Beneficiary> findByProfileStatus(ProfileStatus status, Pageable pageable);
}
