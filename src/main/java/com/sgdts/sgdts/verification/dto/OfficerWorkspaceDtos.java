package com.sgdts.sgdts.verification.dto;

import com.sgdts.sgdts.verification.*;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

public final class OfficerWorkspaceDtos {
    private OfficerWorkspaceDtos() {}
    public record QueueItem(UUID taskId, UUID applicationId, String applicationReference, String beneficiaryName,
        String schemeName, String district, String state, VerificationStage stage, TaskStatus status,
        LocalDateTime assignedAt, LocalDateTime dueAt, String priority, LocalDateTime submittedAt, java.math.BigDecimal requestedAmount, java.math.BigDecimal eligibilityScore) {}
    public record VisitRequest(LocalDateTime scheduledAt, String location, VisitStatus status, String observations,
        boolean beneficiaryAvailable, boolean documentsPhysicallyVerified, String evidenceReferences,
        String followUpRequirements) {}
    public record ChecklistUpdateRequest(String requirementName, String description, String instructions,
        boolean mandatory, ChecklistResult result, String officerRemarks, String evidenceReference) {}
    public record ReportRequest(VerificationReportOutcome outcome, String findings, String observations,
        String documentVerificationResults, String evidenceReferences, String recommendation,
        String additionalInformationRequired, boolean officerDeclaration) {}
    public record DistrictDecisionRequest(UUID reportId, DistrictAction action, String reason,
            @jakarta.validation.constraints.Size(max = 2000) String beneficiaryInstructions) {
        public DistrictDecisionRequest(UUID reportId, DistrictAction action, String reason) {
            this(reportId, action, reason, null);
        }
    }
    public record ChecklistItemView(UUID id, String itemKey, String requirementName, String description,
        String instructions, boolean mandatory, ChecklistResult result, String officerRemarks,
        String evidenceReference, LocalDateTime verifiedAt, String updatedBy) {}
    public record VisitView(UUID id, UUID taskId, String officerId, LocalDateTime scheduledAt, String location,
        VisitStatus status, String observations, boolean beneficiaryAvailable, boolean documentsPhysicallyVerified,
        String evidenceReferences, String followUpRequirements, LocalDateTime recordedAt) {}
    public record ReportView(UUID id, UUID taskId, UUID applicationId, UUID beneficiaryId, int version,
        String submittedBy, VerificationReportOutcome outcome, String findings, String observations,
        String documentVerificationResults, String evidenceReferences, String recommendation,
        String additionalInformationRequired, LocalDateTime submittedAt) {}
    public record ReviewView(UUID id, UUID taskId, UUID applicationId, UUID reportId, String reviewerOfficerId,
        DistrictAction action, String reason, LocalDateTime recordedAt) {}
    public record AuditView(UUID id, UUID taskId, UUID applicationId, String actorId, String actorRole,
        String action, String resourceType, UUID resourceId, String reason, String outcome, LocalDateTime occurredAt) {}
    public record DocumentView(UUID id, UUID documentGroupId, int versionNumber, boolean currentVersion,
        String sha256, String reviewStatus, String reviewedBy, LocalDateTime reviewedAt, String rejectionReason,
        String documentType, String fileName, String contentType, long fileSize, String notes, LocalDateTime uploadedAt) {}
    public record EvidenceView(UUID id,UUID taskId,String officerId,String evidenceType,String fileName,String contentType,long fileSize,String notes,LocalDateTime uploadedAt){}
    public record WorkspaceDetail(TaskResponse task, String applicationReference, String beneficiaryName,
        UUID beneficiaryId, String beneficiaryPhone, String beneficiaryAddress, String district, String state,
        String schemeName, String schemeDescription, String applicationStatus, String requestedAmount,
        String eligibilityScore, String eligibilityOutcome, String eligibilityDetails,
        List<DocumentView> documents, List<EvidenceView> evidence, List<ChecklistItemView> checklist, List<VisitView> visits,
        List<ReportView> reports, List<ReviewView> districtDecisions, List<AuditView> auditHistory) {}
    public record NotificationView(UUID id, String eventType, String message, UUID applicationId, UUID taskId,
        boolean read, LocalDateTime createdAt) {}
    public record DashboardMetrics(long assignedApplications,long pendingTasks,long completedTasks,long overdueTasks,
        long escalatedTasks,long reportsAwaitingDistrictReview,long returnedForClarification,
        long recommendedApproval,long recommendedRejection,Double averageTurnaroundHours) {}
}
