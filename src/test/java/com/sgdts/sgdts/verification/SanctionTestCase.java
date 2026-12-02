package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.security.*;
import java.math.BigDecimal;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;

/** Assigns the pending tasks created by the real application-submission workflow. */
public final class SanctionTestCase {
    public static AccountPrincipal principal(SgdtsRole role) {
        String id=role.name()+"-"+UUID.randomUUID();
        return new AccountPrincipal(UUID.randomUUID(),id+"@example.test",role,id,null);
    }
    public static VerificationTask assign(VerificationTaskRepository tasks, UUID app, VerificationStage stage, AccountPrincipal actor) {
        var task=tasks.findByApplicationId(app).stream().filter(t -> t.getStage()==stage && !t.isTerminal()).findFirst().orElseThrow();
        task.setAssignedOfficerId(actor.officerId());
        return tasks.save(task);
    }
    public static void approveAndValidate(VerificationTaskRepository tasks, SanctionService service, UUID app, BigDecimal amount) {
        var authority=principal(SgdtsRole.SANCTIONING_OFFICER);
        var sanction=assign(tasks,app,VerificationStage.SENIOR_APPROVAL,authority);
        service.decide(sanction.getId(),new SanctionController.Determination(SanctionController.Action.APPROVE,amount,"All required evidence checked"),authority);
        var finance=principal(SgdtsRole.FINANCE_OFFICER);
        var validation=assign(tasks,app,VerificationStage.FINANCE_REVIEW,finance);
        assertThat(service.review(validation.getId(),finance).sanctionedAmount()).isEqualByComparingTo(amount);
        assertThat(service.validate(validation.getId(),finance).financeStatus()).isEqualTo("READY_FOR_DISBURSEMENT");
    }
}
