package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.documents.ApplicationDocumentService;
import com.sgdts.sgdts.security.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/support-tickets")
@RequiredArgsConstructor
public class SupportTicketController {
    private final SupportTicketRepository tickets;
    private final ApplicationAccessService access;
    private final ApplicationDocumentService documents;
    private final OperationalAuditService audit;

    @GetMapping
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<Ticket>> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "false") boolean openOnly, @AuthenticationPrincipal AccountPrincipal actor) {
        if (page < 0) throw new BusinessException("Page number must be non-negative");
        var pageable = PageRequest.of(page, 20, Sort.by("openedAt", "id").descending());
        if (actor.role() == SgdtsRole.ADMINISTRATOR) {
            return ApiResponse.success(PagedResponse.from((openOnly ? tickets.findByResolvedAtIsNull(pageable) : tickets.findAll(pageable)).map(Ticket::from)));
        }
        return ApiResponse.success(PagedResponse.from(tickets.findByBeneficiaryId(beneficiary(actor), pageable).map(Ticket::from)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ApiResponse<Ticket> create(@Valid @RequestBody Create body, @AuthenticationPrincipal AccountPrincipal actor) {
        UUID beneficiaryId = beneficiary(actor);
        if (body.applicationId() != null) access.requireBeneficiary(body.applicationId(), actor);
        if (body.evidenceDocumentId() != null) {
            if (body.applicationId() == null) throw new BusinessException("Select the application containing the evidence");
            var document = documents.metadata(body.applicationId(), body.evidenceDocumentId());
            if (!beneficiaryId.toString().equals(document.getUploadedBy())) throw new AccessDeniedException("Select evidence that you uploaded");
        }
        var ticket = tickets.save(SupportTicket.builder().beneficiaryId(beneficiaryId).applicationId(body.applicationId())
                .evidenceDocumentId(body.evidenceDocumentId()).subject(body.subject().trim()).description(body.description().trim())
                .openedAt(LocalDateTime.now()).build());
        audit.record(actor, "SUPPORT_TICKET_OPENED", "SUPPORT_TICKET", ticket.getId(), ticket.getApplicationId(), null, "SUCCESS", null);
        return ApiResponse.success(Ticket.from(ticket));
    }

    @GetMapping("/{id}/evidence")
    public org.springframework.http.ResponseEntity<byte[]> evidence(@PathVariable UUID id,
            @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireAdmin(actor);
        var ticket = tickets.findById(id).orElseThrow(() -> new NotFoundException("Support ticket", id));
        if (ticket.getEvidenceDocumentId() == null) throw new NotFoundException("Ticket evidence", id);
        var document = documents.metadata(ticket.getApplicationId(), ticket.getEvidenceDocumentId());
        return org.springframework.http.ResponseEntity.ok()
                .header("Cache-Control", "private, no-store")
                .header("X-Content-Type-Options", "nosniff")
                .contentType(org.springframework.http.MediaType.APPLICATION_OCTET_STREAM)
                .body(documents.content(document.getApplicationId(), document.getId(), actor));
    }

    @PostMapping("/{id}/resolve")
    @Transactional
    public ApiResponse<Ticket> resolve(@PathVariable UUID id, @Valid @RequestBody Resolve body,
                                      @AuthenticationPrincipal AccountPrincipal actor) {
        access.requireAdmin(actor);
        var ticket = tickets.findById(id).orElseThrow(() -> new NotFoundException("Support ticket", id));
        if (ticket.getResolvedAt() != null) throw new ConflictException("This support ticket is already resolved");
        ticket.setReply(body.reply().trim());
        ticket.setResolvedAt(LocalDateTime.now());
        audit.record(actor, "SUPPORT_TICKET_RESOLVED", "SUPPORT_TICKET", id, ticket.getApplicationId(), null, "SUCCESS", null);
        return ApiResponse.success(Ticket.from(ticket));
    }

    private UUID beneficiary(AccountPrincipal actor) {
        if (actor.role() != SgdtsRole.BENEFICIARY || actor.beneficiaryId() == null) throw new AccessDeniedException("Beneficiary account required");
        return actor.beneficiaryId();
    }

    public record Create(UUID applicationId, UUID evidenceDocumentId, @NotBlank @Size(max = 160) String subject,
                         @NotBlank @Size(max = 4000) String description) {}
    public record Resolve(@NotBlank @Size(max = 4000) String reply) {}
    public record Ticket(UUID id, UUID applicationId, UUID evidenceDocumentId, String subject, String description,
                         String reply, LocalDateTime openedAt, LocalDateTime resolvedAt) {
        static Ticket from(SupportTicket t) {
            return new Ticket(t.getId(), t.getApplicationId(), t.getEvidenceDocumentId(), t.getSubject(),
                    t.getDescription(), t.getReply(), t.getOpenedAt(), t.getResolvedAt());
        }
    }
}
