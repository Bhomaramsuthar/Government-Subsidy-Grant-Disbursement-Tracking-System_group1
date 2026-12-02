package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.application.ApplicationService;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.compliance.dto.*;
import com.sgdts.sgdts.disbursement.*;
import com.sgdts.sgdts.documents.ApplicationDocumentRepository;
import com.sgdts.sgdts.scheme.SchemeRepository;
import com.sgdts.sgdts.security.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ComplianceServiceTest {
    @Mock ComplianceRequirementRepository requirements;
    @Mock ApplicationService applications;
    @Mock NonComplianceService nonCompliance;
    @Mock ApplicationDocumentRepository documents;
    @Mock OperationalAuditService audit;
    @Mock SchemeRepository schemes;
    @Mock SchemeComplianceRequirementRepository templates;
    @Mock DisbursementStageRepository stages;
    @Mock DisbursementPlanRepository plans;
    @Mock com.sgdts.sgdts.documents.DocumentAccessService documentAccess;
    @Mock com.sgdts.sgdts.notification.BeneficiaryNotificationService notifications;
    @Mock ApplicationAccessService applicationAccess;
    Clock clock=Clock.fixed(Instant.parse("2026-11-10T10:00:00Z"),ZoneId.of("Asia/Kolkata"));
    ComplianceService service;
    UUID applicationId=UUID.randomUUID(),beneficiaryId=UUID.randomUUID(),requirementId=UUID.randomUUID();
    ComplianceRequirement requirement;
    AccountPrincipal beneficiary,officer,admin;

    @BeforeEach void setup(){
        service=new ComplianceService(requirements,applications,nonCompliance,clock,documents,audit,schemes,templates,stages,plans,documentAccess,notifications,applicationAccess);
        beneficiary=new AccountPrincipal(UUID.randomUUID(),"citizen@example.test",SgdtsRole.BENEFICIARY,null,beneficiaryId);
        officer=new AccountPrincipal(UUID.randomUUID(),"officer@example.test",SgdtsRole.DISTRICT_OFFICER,"DISTRICT-1",null);
        admin=new AccountPrincipal(UUID.randomUUID(),"admin@example.test",SgdtsRole.ADMINISTRATOR,null,null);
        requirement=ComplianceRequirement.builder().id(requirementId).applicationId(applicationId).beneficiaryId(beneficiaryId)
                .requirementType(ComplianceRequirementType.DOCUMENT_SUBMISSION).description("Income certificate")
                .dueDate(LocalDate.of(2026,11,15)).mandatory(true).status(ComplianceStatus.PENDING).build();
    }

    @Test void onlyOwningBeneficiaryMaySubmitAndIdentityComesFromPrincipal(){
        when(requirements.findById(requirementId)).thenReturn(Optional.of(requirement));
        when(requirements.save(any())).thenAnswer(i->i.getArgument(0));
        var submitted=service.submitCompliance(requirementId,SubmitComplianceRequest.builder().submittedBy("SPOOFED").remarks("Uploaded certificate").build(),beneficiary);
        assertThat(submitted.getStatus()).isEqualTo(ComplianceStatus.SUBMITTED);
        assertThat(submitted.getSubmittedBy()).isEqualTo(beneficiaryId.toString());
        var other=new AccountPrincipal(UUID.randomUUID(),"other@example.test",SgdtsRole.BENEFICIARY,null,UUID.randomUUID());
        assertThatThrownBy(()->service.submitCompliance(requirementId,SubmitComplianceRequest.builder().remarks("try").build(),other))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
    }

    @Test void beneficiaryCannotVerifyAndOfficerIdentityIsServerDerived(){
        requirement.setStatus(ComplianceStatus.SUBMITTED);
        when(requirements.findById(requirementId)).thenReturn(Optional.of(requirement));
        when(requirements.save(any())).thenAnswer(i->i.getArgument(0));
        var decision=VerifyComplianceRequest.builder().verifiedBy("SPOOFED").approved(true).remarks("Evidence checked against record").build();
        assertThatThrownBy(()->service.verifyCompliance(requirementId,decision,beneficiary)).isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        var verified=service.verifyCompliance(requirementId,decision,officer);
        assertThat(verified.getStatus()).isEqualTo(ComplianceStatus.VERIFIED);
        assertThat(verified.getVerifiedBy()).isEqualTo(officer.officerId());
        verify(nonCompliance).resolveOpenFlagForRequirement(requirementId,"Evidence checked against record",officer);
    }

    @Test void waiverRequiresAdministratorAndDocumentedReason(){
        when(requirements.findById(requirementId)).thenReturn(Optional.of(requirement));
        when(requirements.save(any())).thenAnswer(i->i.getArgument(0));
        assertThatThrownBy(()->service.waiveCompliance(requirementId,"",admin)).isInstanceOf(com.sgdts.sgdts.common.BusinessException.class);
        var waived=service.waiveCompliance(requirementId,"Statutory exception order 14/2026",admin);
        assertThat(waived.getStatus()).isEqualTo(ComplianceStatus.WAIVED);
        assertThat(waived.getRemarks()).contains("14/2026");
    }

    @Test void eachMandatoryStageTemplateNeedsItsOwnSatisfiedRecord() {
        UUID planId = UUID.randomUUID(), stageId = UUID.randomUUID(), schemeId = UUID.randomUUID();
        var stage = DisbursementStage.builder().id(stageId).planId(planId).stageName("Installation").build();
        var plan = DisbursementPlan.builder().id(planId).applicationId(applicationId).build();
        var app = GrantApplication.builder().id(applicationId).schemeId(schemeId).schemeConfigVersion(3).build();
        var first = SchemeComplianceRequirement.builder().id(UUID.randomUUID()).mandatory(true).build();
        var second = SchemeComplianceRequirement.builder().id(UUID.randomUUID()).mandatory(true).build();
        when(stages.findById(stageId)).thenReturn(Optional.of(stage));
        when(plans.findById(planId)).thenReturn(Optional.of(plan));
        when(applications.findApplication(applicationId)).thenReturn(app);
        when(templates.findBySchemeIdAndSchemeConfigVersionAndStageNameIgnoreCase(schemeId, 3, "Installation"))
                .thenReturn(List.of(first, second));
        requirement.setTemplateId(first.getId());
        requirement.setStatus(ComplianceStatus.VERIFIED);
        var outstanding = ComplianceRequirement.builder().applicationId(applicationId).templateId(second.getId())
                .mandatory(true).status(ComplianceStatus.PENDING).build();
        when(requirements.findByStageIdAndMandatoryTrue(stageId))
                .thenReturn(List.of(requirement));
        assertThat(service.isStageComplianceMet(stageId)).isFalse();
        assertThat(service.stageComplianceBlockers(stageId)).singleElement()
                .satisfies(blocker -> {
                    assertThat(blocker.templateId()).isEqualTo(second.getId());
                    assertThat(blocker.status()).isEqualTo("MISSING");
                });

        var optional = ComplianceRequirement.builder().applicationId(applicationId)
                .mandatory(false).status(ComplianceStatus.PENDING).build();
        when(requirements.findByApplicationIdAndStageNameIgnoreCase(applicationId, "Installation"))
                .thenReturn(List.of(optional));
        when(requirements.findByStageIdAndMandatoryTrue(stageId)).thenReturn(List.of(requirement, outstanding));
        assertThat(service.isStageComplianceMet(stageId)).isFalse();
        outstanding.setStatus(ComplianceStatus.REJECTED);
        assertThat(service.stageComplianceBlockers(stageId)).singleElement()
                .satisfies(blocker -> assertThat(blocker.status()).isEqualTo("REJECTED"));
        outstanding.setStatus(ComplianceStatus.WAIVED);
        assertThat(service.isStageComplianceMet(stageId)).isTrue();
        outstanding.setStatus(ComplianceStatus.VERIFIED);
        assertThat(service.isStageComplianceMet(stageId)).isTrue();
    }

    @Test void overdueDateBoundaryCreatesFlagOnlyAfterDueDate(){
        requirement.setDueDate(LocalDate.now(clock));
        when(requirements.findByDueDateLessThanAndStatusNotIn(eq(LocalDate.now(clock)),anyCollection())).thenReturn(List.of());
        assertThat(service.checkAndProcessOverdue()).isZero();
        requirement.setDueDate(LocalDate.now(clock).minusDays(1));
        when(requirements.findByDueDateLessThanAndStatusNotIn(eq(LocalDate.now(clock)),anyCollection())).thenReturn(List.of(requirement));
        when(requirements.save(any())).thenAnswer(i->i.getArgument(0));
        assertThat(service.checkAndProcessOverdue()).isEqualTo(1);
        assertThat(requirement.getStatus()).isEqualTo(ComplianceStatus.OVERDUE);
        verify(nonCompliance).createFlagForOverdue(requirement,1L);
    }
}
