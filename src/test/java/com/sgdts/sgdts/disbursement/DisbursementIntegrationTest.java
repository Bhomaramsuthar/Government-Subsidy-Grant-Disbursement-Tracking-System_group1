package com.sgdts.sgdts.disbursement;

import com.sgdts.sgdts.analytics.AnalyticsService;
import com.sgdts.sgdts.analytics.dto.AnalyticsFilter;
import com.sgdts.sgdts.application.ApplicationService;
import com.sgdts.sgdts.application.ApplicationStatus;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.beneficiary.BeneficiaryService;
import com.sgdts.sgdts.beneficiary.dto.BeneficiaryResponse;
import com.sgdts.sgdts.beneficiary.dto.RegisterBeneficiaryRequest;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.compliance.ComplianceRequirementType;
import com.sgdts.sgdts.compliance.ComplianceService;
import com.sgdts.sgdts.compliance.dto.ComplianceRequirementResponse;
import com.sgdts.sgdts.compliance.dto.CreateComplianceRequirementRequest;
import com.sgdts.sgdts.compliance.dto.SubmitComplianceRequest;
import com.sgdts.sgdts.compliance.dto.VerifyComplianceRequest;
import com.sgdts.sgdts.disbursement.dto.CreateDisbursementPlanRequest;
import com.sgdts.sgdts.disbursement.dto.CreateDisbursementStageRequest;
import com.sgdts.sgdts.disbursement.dto.DisbursementPlanResponse;
import com.sgdts.sgdts.disbursement.dto.DisbursementStageResponse;
import com.sgdts.sgdts.scheme.CriterionType;
import com.sgdts.sgdts.scheme.SchemeService;
import com.sgdts.sgdts.scheme.dto.CreateSchemeRequest;
import com.sgdts.sgdts.scheme.dto.CriterionDto;
import com.sgdts.sgdts.scheme.dto.RoutingRuleDto;
import com.sgdts.sgdts.scheme.dto.SchemeResponse;
import com.sgdts.sgdts.utilization.FundUtilizationService;
import com.sgdts.sgdts.utilization.dto.FundUtilizationResponse;
import com.sgdts.sgdts.utilization.dto.RecordUtilizationRequest;
import com.sgdts.sgdts.utilization.dto.UtilizationSummaryResponse;
import com.sgdts.sgdts.verification.Decision;
import com.sgdts.sgdts.verification.VerificationService;
import com.sgdts.sgdts.verification.VerificationTaskRepository;
import com.sgdts.sgdts.verification.dto.RecordDecisionRequest;
import com.sgdts.sgdts.verification.dto.WorkflowResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(properties="spring.datasource.url=jdbc:h2:mem:phase6_flow;DB_CLOSE_DELAY=-1")
@org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc
class DisbursementIntegrationTest {

    @Autowired PaymentBatchService payments;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @Autowired com.sgdts.sgdts.verification.OfficerProfileRepository officerProfiles;
    @Autowired org.springframework.test.web.servlet.MockMvc mvc;
    @Autowired com.sgdts.sgdts.audit.OperationalAuditRepository audit;
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean MockPaymentGateway gateway;

    @Autowired
    private BeneficiaryService beneficiaryService;

    @Autowired
    private SchemeService schemeService;

    @Autowired
    private ApplicationService applicationService;

    @Autowired
    private VerificationService verificationService;

    @Autowired private com.sgdts.sgdts.verification.SanctionService sanctions;

    @Autowired private VerificationTaskRepository taskRepository;

    @Autowired
    private DisbursementService disbursementService;

    @Autowired
    private ComplianceService complianceService;

    @Autowired
    private FundUtilizationService utilizationService;

    @Autowired
    private AnalyticsService analyticsService;

    @Test
    @DisplayName("Complete Milestone 3 Workflow: Application approval -> Disbursement Plan -> Stages -> Compliance verification -> Disbursement -> Utilization tracking -> Analytics")
    void testCompleteMilestone3Lifecycle() throws Exception {
        // 1. Register Beneficiary
        RegisterBeneficiaryRequest regReq = RegisterBeneficiaryRequest.builder()
                .fullName("Pooja Sharma")
                .email("pooja.sharma." + System.currentTimeMillis() + "@example.gov")
                .aadhaarNumber("812345678903")
                .phone("+91-9876500000")
                .address("45 Green Valley Road")
                .district("Pune")
                .state("Maharashtra")
                .dateOfBirth(LocalDate.of(1990, 5, 15))
                .build();
        BeneficiaryResponse beneficiary = beneficiaryService.register(regReq);

        // 2. Create Scheme
        CreateSchemeRequest schemeReq = CreateSchemeRequest.builder()
                .name("Solar Irrigation Subsidy " + System.currentTimeMillis())
                .description("Subsidy for solar pump installations")
                .minGrantAmount(new BigDecimal("10000.00"))
                .maxGrantAmount(new BigDecimal("200000.00"))
                .criteria(List.of(
                        CriterionDto.builder()
                                .criterionId("annual_income")
                                .type(CriterionType.NUMERIC_MAX)
                                .expectedValue("600000")
                                .weight(new BigDecimal("100.0"))
                                .mandatory(true)
                                .build()
                ))
                .routingRules(List.of(
                        RoutingRuleDto.builder()
                                .minScore(new BigDecimal("50.0"))
                                .maxScore(new BigDecimal("100.0"))
                                .minGrantAmount(new BigDecimal("10000.00"))
                                .maxGrantAmount(new BigDecimal("200000.00"))
                                .stages(List.of("INITIAL_REVIEW"))
                                .build()
                ))
                .build();
        SchemeResponse scheme = schemeService.createScheme(schemeReq);
        schemeService.activateScheme(scheme.getId());

        // 3. Create Draft Application for 100,000.00 and submit
        com.sgdts.sgdts.application.dto.CreateApplicationRequest appReq =
                new com.sgdts.sgdts.application.dto.CreateApplicationRequest();
        appReq.setBeneficiaryId(beneficiary.getId());
        appReq.setSchemeId(scheme.getId());
        appReq.setRequestedAmount(new BigDecimal("100000.00"));
        appReq.setEligibilityData(Map.of("annual_income", "300000"));

        com.sgdts.sgdts.application.dto.ApplicationResponse draft = applicationService.createDraft(appReq);
        applicationService.submitApplication(draft.getId());

        // 4. Verify & Approve Application
        WorkflowResponse workflow = verificationService.getWorkflow(draft.getId());
        UUID taskId = workflow.getTasks().get(0).getId();
        var initialTask = taskRepository.findById(taskId).orElseThrow();
        initialTask.setAssignedOfficerId("OFFICER-FIELD");
        initialTask.setAssignedOfficerType(com.sgdts.sgdts.verification.OfficerType.FIELD_VERIFICATION);
        taskRepository.save(initialTask);

        RecordDecisionRequest decReq = new RecordDecisionRequest();
        decReq.setDecision(Decision.APPROVE);
        decReq.setActorId("OFFICER-FIELD");
        decReq.setComments("Applicant is fully qualified");
        verificationService.recordDecision(taskId, decReq);

        com.sgdts.sgdts.verification.SanctionTestCase.approveAndValidate(taskRepository,sanctions,draft.getId(),new BigDecimal("100000"));
        GrantApplication approvedApp = applicationService.findApplication(draft.getId());
        assertThat(approvedApp.getStatus()).isEqualTo(ApplicationStatus.APPROVED);

        // 5. Create Disbursement Plan for approved application
        CreateDisbursementPlanRequest planReq = CreateDisbursementPlanRequest.builder()
                .applicationId(approvedApp.getId())
                .notes("Disbursement in two equal tranches")
                .createdBy("FINANCE_ADMIN")
                .build();

        DisbursementPlanResponse planResp = disbursementService.createPlan(planReq);
        assertThat(planResp.getPlanStatus()).isEqualTo(DisbursementStatus.DRAFT);
        assertThat(planResp.getTotalSanctionedAmount()).isEqualByComparingTo("100000.00");

        // 6. Add Stage 1 (40,000.00)
        CreateDisbursementStageRequest stage1Req = CreateDisbursementStageRequest.builder()
                .stageNumber(1)
                .stageName("Advance Tranche")
                .amount(new BigDecimal("40000.00"))
                .scheduledDate(LocalDate.now().plusDays(7))
                .releaseCondition("Submission of quotation and supplier agreement")
                .build();
        DisbursementStageResponse stage1 = disbursementService.addStage(planResp.getId(), stage1Req);
        assertThat(stage1.getStatus()).isEqualTo(DisbursementStageStatus.SCHEDULED);

        // Try to activate plan now -> should fail because 40k != 100k
        assertThatThrownBy(() -> disbursementService.activatePlan(planResp.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("must equal total sanctioned amount");

        // Add Stage 2 (60,000.00)
        CreateDisbursementStageRequest stage2Req = CreateDisbursementStageRequest.builder()
                .stageNumber(2)
                .stageName("Final Tranche")
                .amount(new BigDecimal("20000.00"))
                .scheduledDate(LocalDate.now().plusDays(30))
                .releaseCondition("Installation certificate and utilization report")
                .build();
        DisbursementStageResponse stage2 = disbursementService.addStage(planResp.getId(), stage2Req);
        assertThat(stage2.getStatus()).isEqualTo(DisbursementStageStatus.SCHEDULED);

        var stage3 = disbursementService.addStage(planResp.getId(), CreateDisbursementStageRequest.builder()
                .stageNumber(3).stageName("Final inspection").amount(new BigDecimal("30000.00"))
                .scheduledDate(LocalDate.now().plusDays(35)).build());
        var stage4 = disbursementService.addStage(planResp.getId(), CreateDisbursementStageRequest.builder()
                .stageNumber(4).stageName("Retention").amount(new BigDecimal("10000.00"))
                .scheduledDate(LocalDate.now().plusDays(40)).build());

        assertThatThrownBy(() -> payments.create(List.of(stage1.getId()))).hasMessageContaining("READY");

        // 7. Activate Plan -> now sum is 100k, should succeed!
        DisbursementPlanResponse activatedPlan = disbursementService.activatePlan(planResp.getId());
        assertThat(activatedPlan.getPlanStatus()).isEqualTo(DisbursementStatus.ACTIVE);

        // 8. Add mandatory Compliance Requirement for Stage 1
        CreateComplianceRequirementRequest compReq = CreateComplianceRequirementRequest.builder()
                .applicationId(approvedApp.getId())
                .stageId(stage1.getId())
                .requirementType(ComplianceRequirementType.DOCUMENT_SUBMISSION)
                .description("Supplier Agreement Copy")
                .dueDate(LocalDate.now().plusDays(5))
                .mandatory(true)
                .build();
        var complianceAdmin = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "admin@example.test",
                com.sgdts.sgdts.security.SgdtsRole.ADMINISTRATOR, null, null);
        var complianceBeneficiary = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "citizen@example.test",
                com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY, null, approvedApp.getBeneficiaryId());
        var complianceOfficer = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "field-reviewer@example.test",
                com.sgdts.sgdts.security.SgdtsRole.FIELD_VERIFICATION_OFFICER, initialTask.getAssignedOfficerId(), null);
        ComplianceRequirementResponse comp = complianceService.createRequirement(compReq, complianceAdmin);
        assertThat(comp.getStatus()).isEqualTo(com.sgdts.sgdts.compliance.ComplianceStatus.PENDING);

        // 9. Attempt to prepare Stage 1 before compliance verified -> fails
        assertThatThrownBy(() -> disbursementService.prepareStage(stage1.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("mandatory compliance requirements are not verified");

        // 10. Submit and Verify compliance
        complianceService.submitCompliance(comp.getId(), SubmitComplianceRequest.builder()
                .submittedBy("IGNORED_CLIENT_ID")
                .remarks("Attached supplier agreement")
                .build(), complianceBeneficiary);

        complianceService.verifyCompliance(comp.getId(), VerifyComplianceRequest.builder()
                .verifiedBy("IGNORED_CLIENT_ID")
                .approved(true)
                .remarks("Agreement verified valid")
                .build(), complianceOfficer);

        // 11. Prepare Stage 1 -> succeeds, status READY
        DisbursementStageResponse readyStage1 = disbursementService.prepareStage(stage1.getId());
        assertThat(readyStage1.getStatus()).isEqualTo(DisbursementStageStatus.READY);

        var financeTask = taskRepository.findByApplicationId(approvedApp.getId()).stream()
                .filter(t -> t.getStage()==com.sgdts.sgdts.verification.VerificationStage.FINANCE_REVIEW).findFirst().orElseThrow();
        var finance = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "finance@example.test",
                com.sgdts.sgdts.security.SgdtsRole.FINANCE_OFFICER, financeTask.getAssignedOfficerId(), null);
        // Both finance queues are backed by the authenticated assignment and paginated in SQL.
        for (String path : List.of("/disbursement-plans/eligible-applications","/disbursement-stages/ready")) {
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1"+path).with(as(finance)))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.totalElements").value(1));
        }
        var batch = payments.create(List.of(stage1.getId()));
        assertThat(batch.totalAmount()).isEqualByComparingTo("40000");
        payments.validate(batch.id());
        // A new requirement between validation and processing must block the processor.
        var late = complianceService.createRequirement(compReq, complianceAdmin);
        assertThatThrownBy(() -> payments.process(batch.id())).hasMessageContaining("compliance");
        complianceService.waiveCompliance(late.getId(), "Document independently certified", complianceAdmin);
        var job = batch.payments().getFirst();
        org.mockito.Mockito.doReturn(new PaymentGateway.GatewayResult(false,null,"Internal test decline"))
                .doCallRealMethod().when(gateway).process(job.id(),job.amount());

        var url = "/api/v1/payment-batches/" + batch.id() + "/process";
        var post = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url);
        mvc.perform(post).andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isUnauthorized());
        for (var role : List.of("ADMINISTRATOR","SANCTIONING_OFFICER","BENEFICIARY","AUDITOR","DISTRICT_OFFICER","FINANCE_OFFICER")) {
            var other = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(),"other@example.test",
                    com.sgdts.sgdts.security.SgdtsRole.valueOf(role),"UNASSIGNED",null);
            mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(as(other)))
                    .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        }
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post(url).with(as(finance)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.status").value("FAILED"));
        assertThat(disbursementService.getStage(stage1.getId()).getStatus()).isEqualTo(DisbursementStageStatus.READY);
        assertThat(utilizationService.listByStage(stage1.getId())).isEmpty();
        var retried=payments.retry(job.id());
        assertThat(retried.status()).isEqualTo(PaymentBatchStatus.COMPLETED);
        assertThat(retried.successfulAmount()).isEqualByComparingTo("40000");
        assertThat(retried.payments().getFirst().transactionReference()).isEqualTo("INTERNAL-"+job.id().toString().toUpperCase());
        assertThat(retried.payments().getFirst().attemptCount()).isEqualTo(2);
        assertThat(disbursementService.getStage(stage1.getId()).getReleasedAt()).isNotNull();
        assertThat(utilizationService.listByStage(stage1.getId())).singleElement().satisfies(u -> {
            assertThat(u.getAmountDisbursed()).isEqualByComparingTo("40000");
            assertThat(u.getAmountUtilized()).isEqualByComparingTo("0");
        });
        assertThatThrownBy(() -> payments.retry(job.id())).hasMessageContaining("Only failed");
        assertThatThrownBy(() -> payments.create(List.of(stage1.getId()))).hasMessageContaining("already exists");
        assertThat(disbursementService.getPlan(planResp.getId()).getPlanStatus()).isEqualTo(DisbursementStatus.ACTIVE);

        // 13. Record utilization by beneficiary
        RecordUtilizationRequest utilReq = RecordUtilizationRequest.builder()
                .applicationId(approvedApp.getId())
                .disbursementStageId(stage1.getId())
                .amountDisbursed(new BigDecimal("40000.00"))
                .amountUtilized(new BigDecimal("35000.00"))
                .utilizationDate(LocalDate.now())
                .category("SOLAR_PUMP_PURCHASE")
                .description("Purchased solar inverter and submersible pump")
                .recordedBy("BENEFICIARY")
                .build();
        var owner = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "beneficiary@example.test",
                com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY, null, beneficiary.getId());
        utilReq.setAmountDisbursed(new BigDecimal("999999.00"));
        FundUtilizationResponse utilResp = utilizationService.submit(utilReq, owner);
        assertThat(utilResp.getUtilizationPercentage()).isEqualByComparingTo("87.5");
        assertThat(utilResp.getAmountDisbursed()).isEqualByComparingTo("40000");
        assertThatThrownBy(() -> utilizationService.decide(utilResp.getId(), true, "Reviewed", owner))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        var adminActor = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "admin@example.test",
                com.sgdts.sgdts.security.SgdtsRole.ADMINISTRATOR, null, null);
        assertThatThrownBy(() -> utilizationService.decide(utilResp.getId(), true, "Reviewed", adminActor))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        var approved = utilizationService.decide(utilResp.getId(), true, "Receipts reconciled", finance);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/utilization?status=VERIFIED").with(as(finance)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.data.content[0].stageRemainingBalance").value(5000));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .get("/api/v1/compliance/monitoring").with(as(adminActor)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers
                        .jsonPath("$.data.remindersEnabled").value(true));
        assertThat(approved.getReviewedBy()).isEqualTo(finance.officerId());
        assertThat(approved.getAmountDisbursed()).isEqualByComparingTo("40000");
        assertThat(audit.findByResourceTypeAndResourceIdOrderByOccurredAtDesc("FUND_UTILIZATION", approved.getId(),
                org.springframework.data.domain.Pageable.unpaged()).getContent()).extracting("action")
                .containsExactly("UTILIZATION_APPROVED", "UTILIZATION_SUBMITTED");

        // 14. Check Utilization Summary
        UtilizationSummaryResponse summary = utilizationService.getSummary(approvedApp.getId());
        assertThat(summary.getTotalDisbursed()).isGreaterThanOrEqualTo(new BigDecimal("40000.00"));
        assertThat(summary.getTotalUtilized()).isEqualTo(new BigDecimal("35000.00"));

        // 15. Check Analytics
        var analyticsAdmin = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "reports@example.gov",
                com.sgdts.sgdts.security.SgdtsRole.ADMINISTRATOR, null, null);
        var filters = new AnalyticsFilter(null, null, "Maharashtra", null, List.of(scheme.getId()), null, null, null);
        var overdueDate = LocalDate.now().minusDays(5);
        UUID overdueId = UUID.randomUUID();
        jdbc.update("""
                insert into compliance_requirements
                (id, application_id, scheme_id, beneficiary_id, scheme_config_version, requirement_type, due_date,
                 status, mandatory, created_at, updated_at)
                values (?,?,?,?,1,'OTHER',?,'PENDING',true,current_timestamp,current_timestamp)
                """, overdueId, approvedApp.getId(), scheme.getId(), beneficiary.getId(), overdueDate);
        jdbc.update("""
                insert into non_compliance_flags (id,application_id,requirement_id,severity,status,created_at)
                values (?,?,?,'HIGH','OPEN',current_timestamp)
                """, UUID.randomUUID(), approvedApp.getId(), overdueId);
        jdbc.update("""
                insert into non_compliance_flags (id,application_id,requirement_id,severity,status,created_at,resolved_at)
                values (?,?,?,'MEDIUM','RESOLVED',current_timestamp,current_timestamp)
                """, UUID.randomUUID(), approvedApp.getId(), overdueId);
        var report = analyticsService.report(filters, analyticsAdmin);
        assertThat(report.summary().value("applications")).isEqualByComparingTo("1");
        assertThat(report.summary().value("approved")).isEqualByComparingTo("1");
        assertThat(report.summary().value("sanctioned")).isEqualByComparingTo("100000.00");
        assertThat(report.summary().value("disbursed")).isEqualByComparingTo("40000.00");
        assertThat(report.summary().value("utilized")).isEqualByComparingTo("35000.00");
        assertThat(report.summary().value("utilization_percentage")).isEqualByComparingTo("87.50");
        assertThat(report.regions()).extracting(row -> row.key()).containsExactly("pune");
        assertThat(report.schemes()).extracting(row -> row.key()).containsExactly(scheme.getId().toString());

        assertThat(report.summary().value("compliance_overdue")).isEqualByComparingTo("1");
        assertThat(report.summary().value("severity_high")).isEqualByComparingTo("1");
        assertThat(report.summary().value("severity_medium")).isEqualByComparingTo("0");
        assertThat(report.summary().value("flag_resolution_percentage")).isEqualByComparingTo("50.00");
        assertThat(report.summary().value("approval_percentage")).isEqualByComparingTo("100.00");
        var excluded = new AnalyticsFilter(null, LocalDate.of(2000, 1, 1), null, null, List.of(scheme.getId()), null, null, null);
        assertThat(analyticsService.report(excluded, analyticsAdmin).summary().value("utilization_percentage"))
                .isEqualByComparingTo("0.00");
        var beneficiaryActor = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "beneficiary@example.gov",
                com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY, null, beneficiary.getId());
        assertThatThrownBy(() -> analyticsService.report(filters, beneficiaryActor))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);

        officerProfiles.save(com.sgdts.sgdts.verification.OfficerProfile.builder()
                .officerId("PHASE8-DISTRICT").displayName("District test officer")
                .officerType(com.sgdts.sgdts.verification.OfficerType.DISTRICT_NODAL)
                .stateCode("MH").districtCode("PUN").build());
        jdbc.update("insert into analytics_jurisdictions (id,state_code,district_code,state_name,district_name) values (?,?,?,?,?)",
                UUID.randomUUID(), "MH", "PUN", "Maharashtra", "Pune");
        var districtActor = new com.sgdts.sgdts.security.AccountPrincipal(UUID.randomUUID(), "district@example.gov",
                com.sgdts.sgdts.security.SgdtsRole.DISTRICT_OFFICER, "PHASE8-DISTRICT", null);
        assertThat(analyticsService.report(filters, districtActor).summary().value("applications")).isEqualByComparingTo("1");
        var otherDistrict = new AnalyticsFilter(null, null, "Maharashtra", "Mumbai", List.of(scheme.getId()), null, null, null);
        assertThatThrownBy(() -> analyticsService.report(otherDistrict, districtActor))
                .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
        var csv = org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/analytics/report.csv");
        mvc.perform(csv.param("state", "Maharashtra").param("schemeId", scheme.getId().toString()).with(as(analyticsAdmin)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(result -> assertThat(result.getResponse().getContentAsString())
                        .contains("Maharashtra", scheme.getId().toString(), "\"utilized\",\"35000.00\""));
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/analytics/report.csv")
                        .with(as(beneficiaryActor)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isForbidden());
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/analytics/details")
                        .param("schemeId", scheme.getId().toString()).param("type", "SANCTIONS").param("size", "1")
                        .with(as(analyticsAdmin)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.entries.length()").value(1));

        disbursementService.prepareStage(stage2.getId());
        disbursementService.prepareStage(stage3.getId());
        var mixed=payments.create(List.of(stage2.getId(),stage3.getId()));
        payments.validate(mixed.id());
        var declined=mixed.payments().stream().filter(j->j.stageId().equals(stage3.getId())).findFirst().orElseThrow();
        org.mockito.Mockito.doReturn(new PaymentGateway.GatewayResult(false,null,"Internal decline"))
                .doCallRealMethod().when(gateway).process(declined.id(),declined.amount());
        // Race two independent transactions against the same validated batch.
        var start=new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Boolean> process=()->{
            start.await();
            try { payments.process(mixed.id()); return true; }
            catch (BusinessException duplicate) {
                assertThat(duplicate.getMessage()).contains("Retry failed jobs individually");
                return false;
            }
        };
        try(var pool=java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first=pool.submit(process);
            var second=pool.submit(process);
            start.countDown();
            assertThat(List.of(first.get(10,java.util.concurrent.TimeUnit.SECONDS),
                    second.get(10,java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(true,false);
        }
        var partial=payments.get(mixed.id());
        assertThat(partial.status()).isEqualTo(PaymentBatchStatus.PARTIALLY_FAILED);
        assertThat(partial.successfulAmount()).isEqualByComparingTo("20000");
        assertThat(partial.failedAmount()).isEqualByComparingTo("30000");
        var partialReport = analyticsService.report(filters, analyticsAdmin).summary();
        assertThat(partialReport.value("disbursed")).isEqualByComparingTo("60000.00");
        assertThat(partialReport.value("failed_payment_amount")).isEqualByComparingTo("30000.00");
        assertThat(partialReport.value("successful_payment_amount")).isEqualByComparingTo("60000.00");
        assertThat(partialReport.value("utilized")).isEqualByComparingTo("35000.00");
        assertThat(utilizationService.listByStage(stage2.getId())).hasSize(1);
        assertThat(utilizationService.listByStage(stage3.getId())).isEmpty();
        assertThat(payments.retry(declined.id()).status()).isEqualTo(PaymentBatchStatus.COMPLETED);
        assertThat(utilizationService.listByStage(stage2.getId())).hasSize(1);
        assertThat(utilizationService.listByStage(stage3.getId())).hasSize(1);

        disbursementService.prepareStage(stage4.getId());
        assertThat(disbursementService.releaseStage(stage4.getId()).getStatus()).isEqualTo(DisbursementStageStatus.DISBURSED);
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get("/api/v1/payment-batches?page=0").with(as(finance)))
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath("$.data.totalElements").value(3));
        // All stages disbursed -> Plan should be COMPLETED!
        DisbursementPlanResponse completedPlan = disbursementService.getPlan(planResp.getId());
        assertThat(completedPlan.getActivatedAt()).isNotNull();
        assertThat(completedPlan.getCompletedAt()).isNotNull();
        assertThat(audit.findByResourceTypeAndResourceIdOrderByOccurredAtDesc("DISBURSEMENT_STAGE", stage1.getId(),
                org.springframework.data.domain.Pageable.unpaged()).getContent()).extracting("action")
                .contains("STAGE_CREATED","STAGE_READY","PAYMENT_FAILED","PAYMENT_RETRY","PAYMENT_SUCCESS","DUPLICATE_PAYMENT");
        assertThat(completedPlan.getPlanStatus()).isEqualTo(DisbursementStatus.COMPLETED);

        var submitTogether = new java.util.concurrent.CountDownLatch(1);
        java.util.concurrent.Callable<Boolean> submitExpense = () -> {
            submitTogether.await();
            var expense = RecordUtilizationRequest.builder().applicationId(approvedApp.getId())
                    .disbursementStageId(stage2.getId()).amountUtilized(new BigDecimal("15000.00"))
                    .utilizationDate(LocalDate.now()).category("EQUIPMENT").build();
            try {
                utilizationService.submit(expense, owner);
                return true;
            } catch (BusinessException overBudget) {
                assertThat(overBudget).hasMessageContaining("Cumulative utilization");
                return false;
            }
        };
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first = pool.submit(submitExpense);
            var second = pool.submit(submitExpense);
            submitTogether.countDown();
            assertThat(List.of(first.get(10, java.util.concurrent.TimeUnit.SECONDS),
                    second.get(10, java.util.concurrent.TimeUnit.SECONDS))).containsExactlyInAnyOrder(true, false);
        }
        var expense = utilizationService.listByStage(stage2.getId()).stream()
                .filter(item -> "EQUIPMENT".equals(item.getCategory())).findFirst().orElseThrow();
        var rejected = utilizationService.decide(expense.getId(), false, "Invoice mismatch", finance);
        assertThat(rejected.getReviewReason()).isEqualTo("Invoice mismatch");
        assertThat(submitExpense.call()).isTrue();
    }
    private org.springframework.test.web.servlet.request.RequestPostProcessor as(com.sgdts.sgdts.security.AccountPrincipal actor) {
        var authentication = new org.springframework.security.authentication.UsernamePasswordAuthenticationToken(actor, null,
                List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority("ROLE_"+actor.role().name())));
        return org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.authentication(authentication);
    }
}
