package com.sgdts.sgdts.verification;

import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;

public interface SanctionOrderRepository extends JpaRepository<SanctionOrder,UUID> {
    @org.springframework.data.jpa.repository.Query("select sum(s.sanctionedAmount) from SanctionOrder s, GrantApplication a where s.applicationId = a.id and a.beneficiaryId = :id")
    java.math.BigDecimal totalForBeneficiary(UUID id);

    Optional<SanctionOrder> findByApplicationId(UUID applicationId);
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select s from SanctionOrder s where s.applicationId=:applicationId")
    Optional<SanctionOrder> lockForPlan(UUID applicationId);
    boolean existsByOrderReferenceIgnoreCase(String orderReference);
    boolean existsByApplicationId(UUID applicationId);
}
