package com.sgdts.sgdts.verification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
public interface DistrictReviewRepository extends JpaRepository<DistrictReviewDecision,UUID>{ List<DistrictReviewDecision> findByApplicationIdOrderByRecordedAtDesc(UUID applicationId); List<DistrictReviewDecision> findByReviewerOfficerIdOrderByRecordedAtDesc(String reviewerOfficerId); }
