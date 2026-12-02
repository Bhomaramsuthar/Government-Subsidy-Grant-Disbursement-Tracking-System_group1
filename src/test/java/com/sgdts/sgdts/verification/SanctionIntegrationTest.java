package com.sgdts.sgdts.verification;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sgdts.sgdts.application.*;
import com.sgdts.sgdts.beneficiary.*;
import com.sgdts.sgdts.eligibility.*;
import com.sgdts.sgdts.scheme.*;
import com.sgdts.sgdts.security.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest @AutoConfigureMockMvc
class SanctionIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwords;
    @Autowired VerificationTaskRepository tasks;
    @Autowired VerificationWorkflowRepository workflows;
    @Autowired ApplicationRepository apps;
    @Autowired EligibilityAssessmentRepository assessments;
    @Autowired BeneficiaryRepository beneficiaries;
    @Autowired SchemeRepository schemes;
    @Autowired SanctionOrderRepository orders;
    @Autowired SanctionService service;
    final AccountPrincipal authority=SanctionTestCase.principal(SgdtsRole.SANCTIONING_OFFICER);
    final AccountPrincipal finance=SanctionTestCase.principal(SgdtsRole.FINANCE_OFFICER);
    GrantApplication app;
    VerificationTask senior, initial;
    VerificationWorkflow workflow;
    final BigDecimal requested=new BigDecimal("48000");
    final String root="/api/v1/officer/workspace/tasks/";

    @BeforeEach void setUp() {
        var person=beneficiaries.save(Beneficiary.builder().fullName("Sanction Fixture").email(UUID.randomUUID()+"@example.test")
                .phone("9999999999").address("Ward 3").district("Pune").state("MH").dateOfBirth(LocalDate.of(1990,1,1)).build());
        var scheme=schemes.save(Scheme.builder().name("Equipment grant").minGrantAmount(BigDecimal.ONE).maxGrantAmount(requested).build());
        app=apps.save(GrantApplication.builder().referenceNumber("APP-"+UUID.randomUUID()).beneficiaryId(person.getId()).schemeId(scheme.getId())
                .requestedAmount(requested).status(ApplicationStatus.UNDER_VERIFICATION).currentVerificationStage("SENIOR_APPROVAL").build());
        assessments.save(EligibilityAssessment.builder().applicationId(app.getId()).schemeId(scheme.getId()).outcome(EligibilityOutcome.ELIGIBLE)
                .normalizedScore(BigDecimal.TEN).maxPossibleScore(BigDecimal.TEN).totalScore(BigDecimal.TEN).assessedAt(LocalDateTime.now()).build());
        workflow=workflows.save(VerificationWorkflow.builder().applicationId(app.getId()).schemeId(scheme.getId()).currentStageIndex(1)
                .stages(new ArrayList<>(List.of("INITIAL_REVIEW","SENIOR_APPROVAL","FINANCE_REVIEW"))).build());
        initial=tasks.save(VerificationTask.builder().applicationId(app.getId()).workflowId(workflow.getId()).stage(VerificationStage.INITIAL_REVIEW)
                .assignedOfficerId("FIELD-FIXTURE").status(TaskStatus.COMPLETED).decision(Decision.APPROVE).build());
        senior=tasks.save(VerificationTask.builder().applicationId(app.getId()).workflowId(workflow.getId()).stage(VerificationStage.SENIOR_APPROVAL)
                .assignedOfficerId(authority.officerId()).build());
    }
    String login(AccountPrincipal actor) throws Exception {
        accounts.save(UserAccount.builder().email(actor.email()).role(actor.role()).officerId(actor.officerId())
                .passwordHash(passwords.encode("test-password")).active(true).build());
        var response=mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new AuthController.LoginBody(actor.email(),"test-password"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return "Bearer "+json.readTree(response).at("/data/accessToken").asText();
    }
    SanctionController.Determination decision(SanctionController.Action action,BigDecimal amount,String reason) {
        return new SanctionController.Determination(action,amount,reason);
    }

    @Test void authenticatedOfficersIssueAndValidateAReadOnlyOrder() throws Exception {
        String a=login(authority), f=login(finance), url=root+senior.getId()+"/sanction-decisions";
        byte[] approval=json.writeValueAsBytes(decision(SanctionController.Action.APPROVE,new BigDecimal("36000.50"),"Equipment estimate verified"));
        mvc.perform(post(url).contentType(MediaType.APPLICATION_JSON).content(approval)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/applications/"+app.getId()).header("Authorization",f)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/applications/"+app.getId()+"/eligibility-assessment").header("Authorization",f)).andExpect(status().isForbidden());
        mvc.perform(post(url).header("Authorization",f).contentType(MediaType.APPLICATION_JSON).content(approval)).andExpect(status().isForbidden());
        mvc.perform(post(url).header("Authorization",a).contentType(MediaType.APPLICATION_JSON).content(approval)).andExpect(status().isOk());
        mvc.perform(post(url).header("Authorization",a).contentType(MediaType.APPLICATION_JSON).content(approval)).andExpect(status().isConflict());
        assertThat(apps.findById(app.getId()).orElseThrow().getRequestedAmount()).isEqualByComparingTo(requested);
        var task=SanctionTestCase.assign(tasks,app.getId(),VerificationStage.FINANCE_REVIEW,finance);
        String validate=root+task.getId()+"/financial-validation";
        mvc.perform(get("/api/v1/officer/workspace/tasks").header("Authorization",f))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].applicationId").value(app.getId().toString()));
        mvc.perform(get("/api/v1/applications/"+app.getId()).header("Authorization",f)).andExpect(status().isOk());
        mvc.perform(post(validate).header("Authorization",a)).andExpect(status().isForbidden());
        mvc.perform(post(validate).header("Authorization",f).contentType(MediaType.APPLICATION_JSON).content("{\"amount\":1}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post(validate).header("Authorization",f)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sanctionedAmount").value(36000.50)).andExpect(jsonPath("$.data.financeStatus").value("READY_FOR_DISBURSEMENT"))
                .andExpect(jsonPath("$.data.sanctionedBy").value(authority.officerId())).andExpect(jsonPath("$.data.validatedBy").value(finance.officerId()));
        mvc.perform(post(validate).header("Authorization",f)).andExpect(status().isConflict());
    }

    @ParameterizedTest @ValueSource(strings={"-1","0","48000.01","3.001","0.50"})
    void rejectsInvalidSanctionAmount(String value) {
        assertThatThrownBy(()->service.decide(senior.getId(),decision(SanctionController.Action.APPROVE,new BigDecimal(value),"Review concluded"),authority))
                .isInstanceOf(com.sgdts.sgdts.common.BusinessException.class);
        assertThat(orders.findByApplicationId(app.getId())).isEmpty();
    }
    @Test void missingVerificationOrSanctionPreventsProcessing() {
        initial.setDecision(null);tasks.save(initial);
        assertThatThrownBy(()->service.decide(senior.getId(),decision(SanctionController.Action.APPROVE,requested,"Review concluded"),authority))
                .hasMessageContaining("Outstanding verification");
        workflow.setCurrentStageIndex(2);workflows.save(workflow);
        var legacy=tasks.save(VerificationTask.builder().applicationId(app.getId()).workflowId(workflow.getId()).stage(VerificationStage.FINANCE_REVIEW)
                .assignedOfficerId(finance.officerId()).build());
        assertThatThrownBy(()->service.validate(legacy.getId(),finance)).hasMessageContaining("sanction order is missing");
    }
    @ParameterizedTest @ValueSource(strings={"REJECT","RETURN_FOR_CLARIFICATION","REQUEST_ADDITIONAL_DOCUMENTS","REQUEST_ADDITIONAL_VERIFICATION","ESCALATE"})
    void reasonsAndRouting(String name) {
        var action=SanctionController.Action.valueOf(name);
        assertThatThrownBy(()->service.decide(senior.getId(),decision(action,null," "),authority)).hasMessageContaining("reason");
        service.decide(senior.getId(),decision(action,null,"Review residence evidence again"),authority);
        assertThat(orders.findByApplicationId(app.getId())).isEmpty();
        if(action==SanctionController.Action.REJECT) assertThat(apps.findById(app.getId()).orElseThrow().getStatus()).isEqualTo(ApplicationStatus.REJECTED);
        else if(action==SanctionController.Action.ESCALATE) assertThat(tasks.findById(senior.getId()).orElseThrow().getStatus()).isEqualTo(TaskStatus.ESCALATED);
        else assertThat(workflows.findById(workflow.getId()).orElseThrow().currentStageName()).isEqualTo("FIELD_VERIFICATION");
    }
}
