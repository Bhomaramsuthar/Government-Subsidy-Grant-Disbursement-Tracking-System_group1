package com.sgdts.sgdts.documents;

import com.sgdts.sgdts.security.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DocumentAccessServiceTest {
    @Mock ApplicationAccessService applications;
    @Test void adminRoleDoesNotImplyUnrestrictedDocumentAccess(){
        var service=new DocumentAccessService(applications);var admin=new AccountPrincipal(UUID.randomUUID(),"admin@test",SgdtsRole.ADMINISTRATOR,null,null);
        assertThatThrownBy(()->service.requireRead(UUID.randomUUID(),null,admin)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verifyNoInteractions(applications);
    }
    @Test void financeRoleCanReadAssignedFinancialEvidence(){
        var service=new DocumentAccessService(applications);var actor=new AccountPrincipal(UUID.randomUUID(),"finance@test",SgdtsRole.FINANCE_OFFICER,"FIN-01",null);UUID app=UUID.randomUUID();
        service.requireRead(app,"Bank account proof",actor);
        verify(applications).requireRead(app,actor);
    }
    @Test void nonFinanceOfficerCannotReadFinancialCategory(){
        var service=new DocumentAccessService(applications);var actor=new AccountPrincipal(UUID.randomUUID(),"field@test",SgdtsRole.FIELD_VERIFICATION_OFFICER,"FVO-01",null);UUID app=UUID.randomUUID();
        assertThatThrownBy(()->service.requireRead(app,"Bank account proof",actor)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        verify(applications).requireRead(app,actor);
    }
    @Test void financeOfficerCannotReadUnrelatedIdentityEvidence(){
        var finance = new AccountPrincipal(UUID.randomUUID(),"finance@test",SgdtsRole.FINANCE_OFFICER,"FIN-02",null);
        var service = new DocumentAccessService(applications);
        assertThatThrownBy(() -> service.requireRead(UUID.randomUUID(),"Identity certificate",finance))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test void beneficiaryUploadDerivesOwnershipFromSession(){
        var service=new DocumentAccessService(applications);var actor=new AccountPrincipal(UUID.randomUUID(),"citizen@test",SgdtsRole.BENEFICIARY,null,UUID.randomUUID());UUID app=UUID.randomUUID();
        service.requireUpload(app,"Income certificate",actor);
        verify(applications).requireBeneficiary(app,actor);
    }
}
