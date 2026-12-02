package com.sgdts.sgdts.disbursement;

import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.security.ApplicationAccessService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DisbursementAccess {
    private final ApplicationAccessService scope;
    private final DisbursementPlanRepository plans;
    private final DisbursementStageRepository stages;
    private final PaymentJobRepository jobs;

    void application(UUID id) { scope.requireRead(id, PaymentAudit.principal()); }
    void plan(UUID id) { application(plans.findById(id).orElseThrow(() -> new NotFoundException("Plan", id)).getApplicationId()); }
    void stage(UUID id) { plan(stages.findById(id).orElseThrow(() -> new NotFoundException("Stage", id)).getPlanId()); }
    UUID batchId(UUID job) { return jobs.batchIdForJob(job).orElseThrow(() -> new NotFoundException("PaymentJob", job)); }
    void batch(PaymentBatchResponse batch) {
        batch.payments().stream().map(PaymentJobResponse::applicationId).distinct().forEach(this::application);
    }
    PageRequest page(int page) {
        if (page < 0) throw new BusinessException("Page number must be zero or greater");
        return PageRequest.of(page, 20);
    }
}
