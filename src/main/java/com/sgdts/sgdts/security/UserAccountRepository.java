package com.sgdts.sgdts.security;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.UUID;
public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from UserAccount a where a.id = :id")
    Optional<UserAccount> lockById(UUID id);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from UserAccount a where lower(a.officerId) = lower(:officerId)")
    Optional<UserAccount> lockByOfficerId(String officerId);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from UserAccount a where a.role = com.sgdts.sgdts.security.SgdtsRole.ADMINISTRATOR order by a.id")
    java.util.List<UserAccount> lockAdministrators();
    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from UserAccount a where lower(a.email) = lower(:email)")
    Optional<UserAccount> lockByEmail(String email);

    @org.springframework.data.jpa.repository.Lock(jakarta.persistence.LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from UserAccount a where a.passwordResetHash = :hash")
    Optional<UserAccount> lockByResetHash(String hash);

    Optional<UserAccount> findByEmailIgnoreCase(String email);
    boolean existsByEmailIgnoreCase(String email);
    boolean existsByRole(SgdtsRole role);
    Optional<UserAccount> findByOfficerIdIgnoreCase(String officerId);
    java.util.List<UserAccount> findByRoleAndActiveTrueOrderById(SgdtsRole role);
}
