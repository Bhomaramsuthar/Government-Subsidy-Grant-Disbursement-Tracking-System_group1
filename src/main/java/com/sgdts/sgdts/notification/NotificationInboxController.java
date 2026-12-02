package com.sgdts.sgdts.notification;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.common.PagedResponse;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.SgdtsRole;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notification-inbox")
@RequiredArgsConstructor
public class NotificationInboxController {
    private static final String BENEFICIARY_RECIPIENT = """
            (beneficiary_id = :beneficiary or (recipient_account_id = :account and (
                (application_id is null and resource_type = 'USER_ACCOUNT')
                or (resource_type = 'APPLICATION' and :administrator = true)
                or (resource_type = 'PAYMENT_BATCH' and :finance = true)
                or (:finance = true and exists (select 1 from verification_tasks assigned
                    where assigned.application_id=beneficiary_notifications.application_id
                    and assigned.stage='FINANCE_REVIEW' and lower(assigned.assigned_officer_id)=lower(:officer)))
            )))
            """;
    private static final String INBOX = """
            select id, application_id, resource_id, resource_type, template_code as event_type,
                   message_body as message, created_at, read_at,
                   read_at is not null as seen
            from beneficiary_notifications
            where
            """ + BENEFICIARY_RECIPIENT + """
            union all
            select id, application_id, task_id as resource_id, 'VERIFICATION_TASK' as resource_type,
                   event_type, message, created_at, read_at, read as seen
            from officer_notifications where lower(officer_id) = lower(:officer)
            """;
    private final NamedParameterJdbcTemplate jdbc;

    @GetMapping
    public ApiResponse<PagedResponse<Notice>> list(
            @AuthenticationPrincipal AccountPrincipal actor,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) String category, @RequestParam(defaultValue = "false") boolean unread) {
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("Invalid inbox page");
        var params = recipient(actor).addValue("limit", size).addValue("offset", (long) page * size);
        String source = " from (" + INBOX + ") inbox where 1=1";
        if (unread) source += " and not seen";
        if (category != null && !category.isBlank()) {
            if (!category.matches("[A-Z_]{1,40}")) throw new BusinessException("Invalid notification category");
            params.addValue("category", category.replace('_', ':'));
            source += " and (replace(event_type, '_', ':') = :category"
                    + " or replace(event_type, '_', ':') like concat(:category, ':%'))";
        }
        long total = jdbc.queryForObject("select count(*)" + source, params, Long.class);
        var content = jdbc.query("select *" + source + " order by created_at desc, id desc limit :limit offset :offset",
                params, (rs, row) -> {
                    UUID application = rs.getObject("application_id", UUID.class);
                    UUID resource = rs.getObject("resource_id", UUID.class);
                    String resourceType = rs.getString("resource_type");
                    String event = rs.getString("event_type");
                    boolean beneficiary = actor.role() == SgdtsRole.BENEFICIARY;
                    String url = beneficiary && application != null ? "/beneficiary/applications/" + application
                            : event.equals("SUPERVISOR_ESCALATION") ? "/operations/escalations"
                            : event.startsWith("COMPLIANCE_FLAG_") ? "/officer/compliance"
                            : actor.role() == SgdtsRole.ADMINISTRATOR && event.equals("APPLICATION_SUBMITTED") ? "/operations"
                            : "VERIFICATION_TASK".equals(resourceType) ? "/officer/tasks/" + resource
                            : actor.role() == SgdtsRole.FINANCE_OFFICER && resourceType != null
                              && (resourceType.startsWith("DISBURSEMENT_") || resourceType.equals("SANCTION_ORDER")
                                  || resourceType.equals("PAYMENT_BATCH"))
                            ? "/officer/disbursements" : null;
                    String message = switch (event) {
                        case "RETURN_FOR_CLARIFICATION", "REQUEST_ADDITIONAL_DOCUMENTS" -> beneficiary
                                ? "Your application requires a response. Open the tracker to review the request."
                                : rs.getString("message");
                        default -> rs.getString("message");
                    };
                    String severity = event.contains("FAILED") || event.contains("OVERDUE") || event.contains("ESCALATED")
                            ? "WARNING" : "INFO";
                    return new Notice(rs.getObject("id", UUID.class), event, message, severity,
                            application, resource, resourceType, url, rs.getObject("created_at", LocalDateTime.class),
                            rs.getObject("read_at", LocalDateTime.class), rs.getBoolean("seen"));
                });
        return ApiResponse.success(PagedResponse.of(content, page, size, total, (int) Math.ceil((double) total / size)));
    }

    @GetMapping("/unread-count")
    public ApiResponse<Long> unread(@AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(jdbc.queryForObject(
                "select count(*) from (" + INBOX + ") inbox where not seen", recipient(actor), Long.class));
    }

    @PatchMapping("/{id}/read")
    @Transactional
    public ApiResponse<Void> read(@PathVariable UUID id, @AuthenticationPrincipal AccountPrincipal actor) {
        if (markRead(recipient(actor).addValue("id", id), " and id = :id") == 0) {
            throw new NotFoundException("Notification", id);
        }
        return ApiResponse.success(null);
    }

    @PatchMapping("/read-all")
    @Transactional
    public ApiResponse<Integer> readAll(@AuthenticationPrincipal AccountPrincipal actor) {
        return ApiResponse.success(markRead(recipient(actor), null));
    }

    private int markRead(MapSqlParameterSource params, String filter) {
        return jdbc.update("""
                update beneficiary_notifications set read_at = coalesce(read_at, current_timestamp)
                where
                """ + BENEFICIARY_RECIPIENT + (filter == null ? " and read_at is null" : filter), params)
                + jdbc.update("""
                update officer_notifications set read_at = coalesce(read_at, current_timestamp), read = true
                where lower(officer_id) = lower(:officer)
                """ + (filter == null ? " and not read" : filter), params);
    }

    private MapSqlParameterSource recipient(AccountPrincipal actor) {
        if (actor == null) throw new AccessDeniedException("Authentication is required");
        return new MapSqlParameterSource("account", actor.id())
                .addValue("administrator", actor.role() == SgdtsRole.ADMINISTRATOR)
                .addValue("finance", actor.role() == SgdtsRole.FINANCE_OFFICER)
                .addValue("beneficiary", actor.role() == SgdtsRole.BENEFICIARY ? actor.beneficiaryId() : null)
                .addValue("officer", switch (actor.role()) {
                    case FIELD_OFFICER, FIELD_VERIFICATION_OFFICER, DISTRICT_OFFICER, SANCTIONING_OFFICER,
                         FINANCE_OFFICER -> actor.officerId();
                    default -> null;
                });
    }

    public record Notice(UUID id, String eventType, String message, String severity, UUID applicationId,
                         UUID resourceId, String resourceType, String actionUrl, LocalDateTime createdAt,
                         LocalDateTime readAt, boolean read) {}
}
