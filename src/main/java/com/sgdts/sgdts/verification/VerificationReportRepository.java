package com.sgdts.sgdts.verification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
public interface VerificationReportRepository extends JpaRepository<VerificationReport,UUID>{ List<VerificationReport> findByTaskIdOrderByReportVersionDesc(UUID taskId); Optional<VerificationReport> findFirstByApplicationIdOrderBySubmittedAtDesc(UUID applicationId); Optional<VerificationReport> findFirstByTaskIdOrderByReportVersionDesc(UUID taskId); }
