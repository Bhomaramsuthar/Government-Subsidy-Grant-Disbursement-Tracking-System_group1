package com.sgdts.sgdts.disbursement;

import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.security.AccountPrincipal;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class PaymentBatchController {
    private final PaymentBatchService service;
    private final DisbursementAccess access;
    public record CreateBatchRequest(@NotEmpty @Size(max=250) List<@NotNull UUID> stageIds) {}

    @PostMapping("/payment-batches")
    public ResponseEntity<ApiResponse<PaymentBatchResponse>> create(@Valid @RequestBody CreateBatchRequest request) {
        request.stageIds().forEach(access::stage);
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Internal batch created",service.create(request.stageIds())));
    }

    @GetMapping("/payment-batches")
    public ApiResponse<?> list(@RequestParam(required=false) Integer page, @AuthenticationPrincipal AccountPrincipal actor) {
        if (page == null) return ApiResponse.success(service.list(actor, Pageable.unpaged()).getContent());
        return ApiResponse.success(PagedResponse.from(service.list(actor, access.page(page))));
    }

    @GetMapping("/payment-batches/{id}")
    public ApiResponse<PaymentBatchResponse> get(@PathVariable UUID id) {
        var batch = service.get(id);
        access.batch(batch);
        return ApiResponse.success(batch);
    }

    @PostMapping("/payment-batches/{id}/validate")
    public ApiResponse<PaymentBatchResponse> validate(@PathVariable UUID id) {
        access.batch(service.get(id));
        return ApiResponse.success(service.validate(id));
    }

    @PostMapping("/payment-batches/{id}/process")
    public ApiResponse<PaymentBatchResponse> process(@PathVariable UUID id) {
        access.batch(service.get(id));
        return ApiResponse.success(service.process(id));
    }

    @GetMapping("/payment-jobs/{id}")
    public ApiResponse<PaymentJobResponse> getJob(@PathVariable UUID id) {
        var job = service.getJob(id);
        access.application(job.applicationId());
        return ApiResponse.success(job);
    }

    @PostMapping("/payment-jobs/{id}/retry")
    public ApiResponse<PaymentBatchResponse> retry(@PathVariable UUID id) {
        var job = service.getJob(id);
        access.application(job.applicationId());
        access.batch(service.get(access.batchId(id)));
        return ApiResponse.success(service.retry(id));
    }
}
