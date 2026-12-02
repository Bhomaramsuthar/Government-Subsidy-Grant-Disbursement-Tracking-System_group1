package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.application.ApplicationStatus;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.ConflictException;
import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.documents.ApplicationDocumentService;
import com.sgdts.sgdts.notification.BeneficiaryNotificationService;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.ApplicationAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional
public class BeneficiaryClarificationService {
    private final BeneficiaryClarificationRepository requests;
    private final VerificationTaskRepository tasks;
    private final ApplicationRepository applications;
    private final ApplicationAccessService access;
    private final ApplicationDocumentService documents;
    private final BeneficiaryNotificationService beneficiaryNotices;
    private final OfficerNotificationRepository officerNotices;

    public void issue(VerificationTask requestingTask, VerificationTask followup, String action, String instructions) {
        var request = requests.save(BeneficiaryClarification.builder().applicationId(requestingTask.getApplicationId())
                .requestingTaskId(requestingTask.getId()).followupTaskId(followup.getId()).action(action)
                .instructions(instructions).requestedAt(LocalDateTime.now()).dueAt(followup.getDueAt()).build());
        beneficiaryNotices.queuePortalNotice(request.getApplicationId(), action, "Your application requires a response. Open the tracker to review the request.");
    }

    @Transactional(readOnly = true)
    public List<View> list(UUID applicationId, AccountPrincipal actor) {
        access.requireRead(applicationId, actor);
        var status = applications.findById(applicationId).orElseThrow().getStatus();
        var byId = tasks.findByApplicationId(applicationId).stream().collect(Collectors.toMap(VerificationTask::getId, t -> t));
        var now = LocalDateTime.now();
        return requests.findByApplicationIdOrderByRequestedAtDesc(applicationId).stream()
                .map(r -> view(r, status, byId.get(r.getFollowupTaskId()), now)).toList();
    }

    public View respond(UUID applicationId, UUID id, String response, UUID evidence, AccountPrincipal actor) {
        access.requireBeneficiary(applicationId, actor);
        var app = applications.findForUpdate(applicationId).orElseThrow();
        var request = requests.findForResponse(id, applicationId).orElseThrow(() -> new NotFoundException("Clarification request", id));
        var followup = tasks.findById(request.getFollowupTaskId()).orElseThrow();
        var now = LocalDateTime.now();
        if (!view(request, app.getStatus(), followup, now).status().equals("AWAITING_RESPONSE")) {
            throw new ConflictException("This request is no longer accepting responses");
        }
        if (request.getAction().equals("REQUEST_ADDITIONAL_DOCUMENTS") && evidence == null) {
            throw new BusinessException("Upload the requested document before responding");
        }
        if (evidence != null) {
            var document = documents.metadata(applicationId, evidence);
            if (!app.getBeneficiaryId().toString().equals(document.getUploadedBy()) || !document.isCurrentVersion()) {
                throw new BusinessException("Select a current document that you uploaded");
            }
        }
        request.setResponse(response.trim());
        request.setEvidenceDocumentId(evidence);
        request.setRespondedAt(now);
        var original = tasks.findById(request.getRequestingTaskId()).orElseThrow();
        notifyOfficer(original);
        if (followup.getAssignedOfficerId() != null && !followup.getAssignedOfficerId().equalsIgnoreCase(original.getAssignedOfficerId())) {
            notifyOfficer(followup);
        }
        return view(request, app.getStatus(), followup, now);
    }

    private void notifyOfficer(VerificationTask task) {
        if (task.getAssignedOfficerId() == null) return;
        officerNotices.save(OfficerNotification.builder().officerId(task.getAssignedOfficerId())
                .applicationId(task.getApplicationId()).taskId(task.getId()).eventType("BENEFICIARY_RESPONSE")
                .message("A beneficiary responded to a clarification request on this case.").build());
    }

    private View view(BeneficiaryClarification r, ApplicationStatus applicationStatus, VerificationTask followup, LocalDateTime now) {
        String status = "AWAITING_RESPONSE";
        if (r.getRespondedAt() != null) status = "RESPONDED";
        else if (applicationStatus != ApplicationStatus.UNDER_VERIFICATION || followup == null || followup.isTerminal()) status = "CLOSED";
        else if (r.getDueAt() != null && now.isAfter(r.getDueAt())) status = "EXPIRED";
        return new View(r.getId(), r.getAction(), r.getInstructions(), r.getRequestedAt(), r.getDueAt(), status,
                r.getResponse(), r.getEvidenceDocumentId(), r.getRespondedAt());
    }

    public record View(UUID id, String action, String instructions, LocalDateTime requestedAt, LocalDateTime dueAt,
                       String status, String response, UUID evidenceDocumentId, LocalDateTime respondedAt) {}
}
