package com.sgdts.sgdts.verification;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.UUID;
public interface FieldVisitRepository extends JpaRepository<FieldVisit,UUID>{ List<FieldVisit> findByTaskIdOrderByScheduledAtDesc(UUID taskId); }
