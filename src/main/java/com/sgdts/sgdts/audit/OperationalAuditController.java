package com.sgdts.sgdts.audit;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.PagedResponse;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.SgdtsRole;
import jakarta.persistence.criteria.Predicate;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Locale;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/audit")
@RequiredArgsConstructor
public class OperationalAuditController {
    private final OperationalAuditRepository repository;

    @GetMapping("/events")
    public ApiResponse<PagedResponse<OperationalAuditEvent>> all(
            @AuthenticationPrincipal AccountPrincipal actor,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size,
            @RequestParam(required = false) LocalDate from, @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) String actorId, @RequestParam(required = false) String role,
            @RequestParam(required = false) String action, @RequestParam(required = false) String resourceType,
            @RequestParam(required = false) UUID resourceId, @RequestParam(required = false) String outcome,
            @RequestParam(required = false) String correlationId) {
        if (actor == null || (actor.role() != SgdtsRole.ADMINISTRATOR && actor.role() != SgdtsRole.AUDITOR)) {
            throw new AccessDeniedException("Auditor or administrator role is required");
        }
        if (page < 0 || size < 1 || size > 100 || (to != null && to.getYear() >= 9999)
                || (from != null && to != null && from.isAfter(to))) {
            throw new BusinessException("Invalid audit page or date range");
        }
        var request = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "occurredAt", "id"));
        return ApiResponse.success(PagedResponse.from(repository.findAll((root, query, builder) -> {
            var filters = new ArrayList<Predicate>();
            if (actorId != null) filters.add(builder.equal(root.get("actorId"), actorId));
            if (role != null) filters.add(builder.equal(root.get("actorRole"), role.toUpperCase(Locale.ROOT)));
            if (action != null) filters.add(builder.equal(root.get("action"), action.toUpperCase(Locale.ROOT)));
            if (resourceType != null) filters.add(builder.equal(root.get("resourceType"), resourceType.toUpperCase(Locale.ROOT)));
            if (resourceId != null) filters.add(builder.equal(root.get("resourceId"), resourceId));
            if (outcome != null) filters.add(builder.equal(root.get("outcome"), outcome.toUpperCase(Locale.ROOT)));
            if (correlationId != null) filters.add(builder.equal(root.get("correlationId"), correlationId));
            if (from != null) filters.add(builder.greaterThanOrEqualTo(root.get("occurredAt"), from.atStartOfDay()));
            if (to != null) filters.add(builder.lessThan(root.get("occurredAt"), to.plusDays(1).atStartOfDay()));
            return builder.and(filters.toArray(Predicate[]::new));
        }, request)));
    }

    @GetMapping("/{type}/{id}")
    public ApiResponse<PagedResponse<OperationalAuditEvent>> resource(
            @AuthenticationPrincipal AccountPrincipal actor, @PathVariable String type, @PathVariable UUID id,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "50") int size) {
        return all(actor, page, size, null, null, null, null, null, type, id, null, null);
    }
}
