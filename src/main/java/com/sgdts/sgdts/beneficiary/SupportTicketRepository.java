package com.sgdts.sgdts.beneficiary;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.UUID;

public interface SupportTicketRepository extends JpaRepository<SupportTicket, UUID> {
    Page<SupportTicket> findByBeneficiaryId(UUID beneficiaryId, Pageable pageable);
    Page<SupportTicket> findByResolvedAtIsNull(Pageable pageable);
}
