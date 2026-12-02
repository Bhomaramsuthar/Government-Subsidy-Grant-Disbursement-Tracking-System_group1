package com.sgdts.sgdts.audit;

import com.sgdts.sgdts.security.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OperationalAuditServiceTest {
    @Mock OperationalAuditRepository repository;
    @Test void auditRedactsBearerTokensAndNationalIdentifierLikeNumbers(){
        when(repository.save(any())).thenAnswer(i->i.getArgument(0));
        var service=new OperationalAuditService(repository);
        var actor=new AccountPrincipal(UUID.randomUUID(),"officer@test",SgdtsRole.FIELD_OFFICER,"FIELD-01",null);
        var event=service.record(actor,"COMPLIANCE_REVIEW","REQUIREMENT",UUID.randomUUID(),UUID.randomUUID(),
                "Checked record 1234 5678 9012", "SUCCESS", "Bearer eyJhbGciOiJIUzI1NiJ9.payload.signature");
        assertThat(event.getReason()).contains("[REDACTED_ID]").doesNotContain("1234");
        assertThat(event.getSafeDetails()).contains("Bearer [REDACTED]").doesNotContain("payload");
    }
}
