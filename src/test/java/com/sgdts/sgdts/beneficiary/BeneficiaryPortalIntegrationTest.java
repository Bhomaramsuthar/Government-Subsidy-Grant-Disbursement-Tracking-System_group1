package com.sgdts.sgdts.beneficiary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sgdts.sgdts.compliance.*;
import com.sgdts.sgdts.compliance.dto.CreateComplianceRequirementRequest;
import com.sgdts.sgdts.disbursement.*;
import com.sgdts.sgdts.disbursement.dto.*;
import com.sgdts.sgdts.scheme.*;
import com.sgdts.sgdts.scheme.dto.*;
import com.sgdts.sgdts.security.*;
import com.sgdts.sgdts.verification.*;
import com.sgdts.sgdts.verification.dto.OfficerWorkspaceDtos.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(properties = "spring.datasource.url=jdbc:h2:mem:phase9_portal;DB_CLOSE_DELAY=-1")
@AutoConfigureMockMvc
class BeneficiaryPortalIntegrationTest {
    private static final String PASSWORD = "beneficiary-test-password";
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JdbcTemplate jdbc;
    @Autowired UserAccountRepository accounts;
    @Autowired SchemeService schemes;
    @Autowired VerificationTaskRepository tasks;
    @Autowired VerificationChecklistRepository checklists;
    @Autowired OfficerWorkspaceService verification;
    @Autowired DisbursementService disbursements;
    @Autowired PaymentBatchService payments;
    @Autowired ComplianceService compliance;
    @Autowired ComplianceReminderService reminders;
    @Autowired EscalationService escalations;
    @Autowired OfficerProfileRepository profiles;
    @Autowired com.sgdts.sgdts.application.ApplicationRepository applications;
    @Autowired com.sgdts.sgdts.eligibility.EligibilityService eligibility;

    @Test
    void beneficiaryCompletesThePersistedWorkflowAndSeesOnlyOwnedResults() throws Exception {
        jdbc.update("insert into analytics_jurisdictions(id,state_code,district_code,state_name,district_name) values(?,?,?,?,?)",
                UUID.randomUUID(), "MH", "PUN", "Maharashtra", "Pune");
        String email = "beneficiary-" + UUID.randomUUID() + "@example.test";
        var registration = register(email);
        UUID beneficiary = UUID.fromString(value(registration, "data"));
        String session = login(email, PASSWORD);
        String otherEmail = "other-" + UUID.randomUUID() + "@example.test";
        register(otherEmail);
        String other = login(otherEmail, PASSWORD);

        mvc.perform(get("/api/v1/beneficiaries/{id}", beneficiary).header("Authorization", session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.age").isNumber());
        mvc.perform(put("/api/v1/beneficiaries/{id}", beneficiary).header("Authorization", session)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("address", "10 Updated Road"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.address").value("10 Updated Road"));
        mvc.perform(get("/api/v1/beneficiaries/{id}", beneficiary).header("Authorization", other)).andExpect(status().isForbidden());

        var amount = new BigDecimal("10000.00");
        var scheme = schemes.createScheme(CreateSchemeRequest.builder().name("Portal grant").description("Equipment assistance")
                .minGrantAmount(amount).maxGrantAmount(amount)
                .criteria(List.of(CriterionDto.builder().type(CriterionType.NUMERIC_MAX).criterionId("income")
                        .expectedValue("300000").weight(BigDecimal.valueOf(100)).mandatory(true).build()))
                .routingRules(List.of(RoutingRuleDto.builder().minScore(BigDecimal.ZERO).maxScore(BigDecimal.valueOf(100))
                        .minGrantAmount(amount).maxGrantAmount(amount).stages(List.of("FIELD_VERIFICATION", "DISTRICT_REVIEW", "SENIOR_APPROVAL")).build()))
                .build());
        mvc.perform(get("/api/v1/schemes/{id}", scheme.getId()).header("Authorization", session)).andExpect(status().isNotFound());
        schemes.activateScheme(scheme.getId());
        mvc.perform(get("/api/v1/schemes").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].routingRules").isEmpty());
        String request = json.writeValueAsString(Map.of("beneficiaryId", beneficiary, "schemeId", scheme.getId(),
                "requestedAmount", amount, "eligibilityData", Map.of("income", "200000")));
        UUID id = UUID.fromString(value(mvc.perform(post("/api/v1/applications").header("Authorization", session)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isCreated()), "data", "id"));
        String root = "/api/v1/applications/" + id;
        mvc.perform(get(root).header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.draftEligibilityData").value("{\"income\":\"200000\"}"));
        byte[] evidence = "%PDF-1.7\nbeneficiary evidence".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String doc = value(mvc.perform(multipart(root + "/documents").file(new MockMultipartFile("file", "evidence.pdf", "application/pdf", evidence))
                        .param("documentType", "Supporting evidence").header("Authorization", session)).andExpect(status().isOk()), "data", "id");
        try (var submissions = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var simultaneous = new java.util.concurrent.CountDownLatch(1);
            java.util.concurrent.Callable<Integer> submit = () -> {
                simultaneous.await();
                return mvc.perform(post(root + "/submit").header("Authorization", session)
                        .header("X-Correlation-ID", "phase11-submission")).andReturn().getResponse().getStatus();
            };
            var first = submissions.submit(submit);
            var second = submissions.submit(submit);
            simultaneous.countDown();
            org.assertj.core.api.Assertions.assertThat(first.get()).isEqualTo(200);
            org.assertj.core.api.Assertions.assertThat(second.get()).isEqualTo(200);
        }
        assertThat(applications.findById(id).orElseThrow().getReferenceNumber()).isNotBlank();
        assertThat(eligibility.getAssessment(id).getNormalizedScore()).isEqualByComparingTo("100.00");
        String duplicate = value(mvc.perform(post("/api/v1/applications").header("Authorization", session)
                .contentType(MediaType.APPLICATION_JSON).content(request)).andExpect(status().isCreated()), "data", "id");
        mvc.perform(post("/api/v1/applications/" + duplicate + "/submit").header("Authorization", session))
                .andExpect(status().isConflict());

        mvc.perform(get(root + "/documents/" + doc + "/content").header("Authorization", session))
                .andExpect(status().isOk()).andExpect(content().bytes(evidence));
        mvc.perform(get(root + "/documents/" + doc + "/content").header("Authorization", other)).andExpect(status().isForbidden());
        mvc.perform(get(root + "/timeline").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.eligibilityOutcome").value("ELIGIBLE"))
                .andExpect(jsonPath("$.data.events[0].label").value("DRAFT_CREATED"));

        var field = SanctionTestCase.principal(SgdtsRole.FIELD_VERIFICATION_OFFICER);
        var coordinator = SanctionTestCase.principal(SgdtsRole.FIELD_OFFICER);
        var district = SanctionTestCase.principal(SgdtsRole.DISTRICT_OFFICER);
        var adminPassword = accounts.findByEmailIgnoreCase(email).orElseThrow().getPasswordHash();
        String adminEmail = "admin-" + UUID.randomUUID() + "@example.test";
        var adminAccount = accounts.save(UserAccount.builder().role(SgdtsRole.ADMINISTRATOR)
                .email(adminEmail).passwordHash(adminPassword).build());
        String adminSession = login(adminEmail, PASSWORD);
        accounts.save(UserAccount.builder().role(field.role()).email(field.email())
                .officerId(field.officerId()).passwordHash(adminPassword).build());
        accounts.save(UserAccount.builder().role(coordinator.role()).email(coordinator.email())
                .officerId(coordinator.officerId()).passwordHash(adminPassword).build());
        accounts.save(UserAccount.builder().role(district.role()).email(district.email())
                .officerId(district.officerId()).passwordHash(adminPassword).build());
        var supervisor = profiles.save(OfficerProfile.builder().officerId(district.officerId()).displayName("District supervisor")
                .officerType(OfficerType.DISTRICT_NODAL).stateCode("MH").districtCode("PUN").build());
        profiles.save(OfficerProfile.builder().officerId(coordinator.officerId()).displayName("Field coordinator")
                .officerType(OfficerType.FIELD_COORDINATOR).stateCode("MH").districtCode("PUN").build());
        profiles.save(OfficerProfile.builder().officerId(field.officerId()).displayName("Field verifier")
                .officerType(OfficerType.FIELD_VERIFICATION).stateCode("MH").districtCode("PUN")
                .supervisorId(supervisor.getId()).build());
        String fieldSession = login(field.email(), PASSWORD);
        String coordinatorSession = login(coordinator.email(), PASSWORD);
        String districtSession = login(district.email(), PASSWORD);
        var firstFieldTask = tasks.findByApplicationId(id).stream()
                .filter(task -> task.getStage() == VerificationStage.FIELD_VERIFICATION).findFirst().orElseThrow();
        tasks.save(VerificationTask.builder().workflowId(firstFieldTask.getWorkflowId()).applicationId(id)
                .stage(VerificationStage.INITIAL_REVIEW).status(TaskStatus.COMPLETED)
                .assignedOfficerId(coordinator.officerId()).assignedOfficerType(OfficerType.FIELD_COORDINATOR)
                .decision(Decision.APPROVE).completedAt(LocalDateTime.now()).build());
        mvc.perform(get("/api/v1/operations").header("Authorization", coordinatorSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data['Active tasks by stage']").exists());
        mvc.perform(get("/api/v1/operations/tasks").header("Authorization", coordinatorSession))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/operations/tasks").header("Authorization", coordinatorSession)
                        .param("escalations", "true")).andExpect(status().isOk());
        for (int attempt = 0; attempt < 2; attempt++) {
            mvc.perform(post("/api/v1/verification/tasks/" + firstFieldTask.getId() + "/reassign")
                            .header("Authorization", adminSession).param("officerId", field.officerId())
                            .param("reason", "Assign field verification for Phase 11 workflow"))
                    .andExpect(status().isOk());
        }
        mvc.perform(get("/api/v1/notification-inbox").header("Authorization", fieldSession).param("category", "TASK_ASSIGNED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        firstFieldTask = tasks.findById(firstFieldTask.getId()).orElseThrow();
        assertThat(firstFieldTask.getAssignedOfficerId()).isEqualTo(field.officerId());
        String fieldWorkspace = "/api/v1/officer/workspace/tasks/" + firstFieldTask.getId();
        mvc.perform(get(fieldWorkspace).header("Authorization", fieldSession)).andExpect(status().isOk());
        mvc.perform(get(fieldWorkspace).header("Authorization", session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/audit/events").header("Authorization", adminSession)
                        .param("action", "TASK_ASSIGNED").param("resourceId", firstFieldTask.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        firstFieldTask.setDueAt(LocalDateTime.now().minusHours(2));
        tasks.save(firstFieldTask);
        var beforeDue = LocalDateTime.now();
        escalations.escalateOverdueTasks(beforeDue);
        escalations.escalateOverdueTasks(beforeDue);
        mvc.perform(get("/api/v1/notification-inbox").header("Authorization", fieldSession).param("category", "TASK_OVERDUE_ESCALATED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].actionUrl").value("/officer/tasks/" + firstFieldTask.getId()));
        mvc.perform(get("/api/v1/notification-inbox").header("Authorization", districtSession).param("category", "SUPERVISOR_ESCALATION"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        String acknowledge = "/api/v1/operations/tasks/" + firstFieldTask.getId() + "/acknowledge";
        mvc.perform(patch(acknowledge).header("Authorization", session)).andExpect(status().isForbidden());
        mvc.perform(patch(acknowledge).header("Authorization", fieldSession)).andExpect(status().isOk());
        mvc.perform(get("/api/v1/operations/tasks").header("Authorization", fieldSession).param("escalations", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].escalationStatus").value("ACKNOWLEDGED"));
        mvc.perform(get("/api/v1/operations/tasks").header("Authorization", fieldSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").exists());
        mvc.perform(get("/api/v1/operations").header("Authorization", fieldSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data['Active tasks by stage']").exists());
        mvc.perform(get("/api/v1/operations/tasks").header("Authorization", districtSession).param("escalations", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get("/api/v1/operations").header("Authorization", districtSession)
                        .param("state", "Maharashtra").param("district", "Nagpur"))
                .andExpect(status().isForbidden());
        var report = report(id, field);
        mvc.perform(get("/api/v1/operations/tasks").header("Authorization", fieldSession).param("escalations", "true"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].escalationStatus").value("RESOLVED"));
        var districtTask = tasks.findByApplicationId(id).stream()
                .filter(task -> task.getStage() == VerificationStage.DISTRICT_REVIEW).findFirst().orElseThrow();
        mvc.perform(post("/api/v1/verification/tasks/" + districtTask.getId() + "/reassign")
                        .header("Authorization", adminSession).param("officerId", district.officerId())
                        .param("reason", "Assign submitted report for district review"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/notification-inbox").header("Authorization", districtSession).param("category", "REPORT_SUBMITTED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        verification.districtDecision(districtTask.getId(), district, new DistrictDecisionRequest(report.id(),
                DistrictAction.REQUEST_ADDITIONAL_DOCUMENTS, "Review reason for authorized officers", "Please attach supporting evidence."));
        var listing = mvc.perform(get(root + "/clarifications").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].instructions").value("Please attach supporting evidence."));
        String clarification = value(listing, "data", "0", "id");
        String response = json.writeValueAsString(Map.of("response", "Here is the requested evidence", "evidenceDocumentId", doc));
        String responseUrl = root + "/clarifications/" + clarification + "/response";
        mvc.perform(post(responseUrl).header("Authorization", other).contentType(MediaType.APPLICATION_JSON).content(response))
                .andExpect(status().isForbidden());
        mvc.perform(post(responseUrl).header("Authorization", session).contentType(MediaType.APPLICATION_JSON).content(response))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("RESPONDED"));
        mvc.perform(post(responseUrl).header("Authorization", session).contentType(MediaType.APPLICATION_JSON).content(response))
                .andExpect(status().isConflict());

        var confirmed = report(id, field);
        var review = SanctionTestCase.assign(tasks, id, VerificationStage.DISTRICT_REVIEW, district);
        verification.districtDecision(review.getId(), district, new DistrictDecisionRequest(confirmed.id(),
                DistrictAction.RECOMMEND_APPROVAL, "Evidence verified and recommendation recorded"));
        var sanctionActor = SanctionTestCase.principal(SgdtsRole.SANCTIONING_OFFICER);
        var sanctionTask = SanctionTestCase.assign(tasks, id, VerificationStage.SENIOR_APPROVAL, sanctionActor);
        accounts.save(UserAccount.builder().role(sanctionActor.role()).email(sanctionActor.email())
                .officerId(sanctionActor.officerId()).passwordHash(adminPassword).build());
        String sanctionSession = login(sanctionActor.email(), PASSWORD);
        String sanctionUrl = "/api/v1/officer/workspace/tasks/" + sanctionTask.getId() + "/sanction-decisions";
        String sanctionDecision = json.writeValueAsString(new SanctionController.Determination(
                SanctionController.Action.APPROVE, amount, "All required evidence checked"));
        for (String unauthorized : List.of(session, districtSession, adminSession)) {
            mvc.perform(post(sanctionUrl).header("Authorization", unauthorized)
                            .contentType(MediaType.APPLICATION_JSON).content(sanctionDecision))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post(sanctionUrl).header("Authorization", sanctionSession)
                        .contentType(MediaType.APPLICATION_JSON).content(sanctionDecision))
                .andExpect(status().isOk());
        var finance = SanctionTestCase.principal(SgdtsRole.FINANCE_OFFICER);
        accounts.save(UserAccount.builder().role(finance.role()).email(finance.email())
                .officerId(finance.officerId()).passwordHash(adminPassword).build());
        profiles.save(OfficerProfile.builder().officerId(finance.officerId()).displayName("Finance officer")
                .officerType(OfficerType.FINANCE_SANCTION).stateCode("MH").districtCode("PUN").build());
        String financeSession = login(finance.email(), PASSWORD);
        mvc.perform(get("/api/v1/audit/events").header("Authorization", financeSession)).andExpect(status().isForbidden());
        var financeTask = tasks.findByApplicationId(id).stream()
                .filter(task -> task.getStage() == VerificationStage.FINANCE_REVIEW).findFirst().orElseThrow();
        mvc.perform(post("/api/v1/verification/tasks/" + financeTask.getId() + "/reassign")
                        .header("Authorization", adminSession).param("officerId", finance.officerId())
                        .param("reason", "Assign financial validation of sanction order"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/notification-inbox").header("Authorization", financeSession).param("category", "TASK_ASSIGNED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        String validationUrl = "/api/v1/officer/workspace/tasks/" + financeTask.getId() + "/financial-validation";
        mvc.perform(post(validationUrl).header("Authorization", financeSession)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"sanctionedAmount\":1}"))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post(validationUrl).header("Authorization", financeSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sanctionedAmount").value(10000))
                .andExpect(jsonPath("$.data.validatedAt").isString());
        var plan = disbursements.createPlan(CreateDisbursementPlanRequest.builder().applicationId(id).createdBy("FINANCE_TEST").build());
        var stage = disbursements.addStage(plan.getId(), CreateDisbursementStageRequest.builder().stageNumber(1)
                .stageName("Equipment grant").amount(amount).scheduledDate(LocalDate.now()).build());
        disbursements.activatePlan(plan.getId());
        var admin = new AccountPrincipal(adminAccount.getId(), adminEmail, SgdtsRole.ADMINISTRATOR, null, null);
        var requirement = compliance.createRequirement(CreateComplianceRequirementRequest.builder()
                .applicationId(id).requirementType(ComplianceRequirementType.DOCUMENT_SUBMISSION)
                .description("Provide installation status").dueDate(LocalDate.now().plusDays(4)).build(), admin);
        String requirementUrl = "/api/v1/compliance/" + requirement.getId();
        mvc.perform(post(requirementUrl + "/submit").header("Authorization", session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"remarks\":\"Installation completed\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SUBMITTED"));
        mvc.perform(get(root + "/compliance-history").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].action").value("COMPLIANCE_SUBMITTED"));
        mvc.perform(post(requirementUrl + "/verify").header("Authorization", session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"approved\":true,\"remarks\":\"Unauthorized decision\"}")).andExpect(status().isForbidden());

        disbursements.prepareStage(stage.getId());
        mvc.perform(get(root + "/beneficiary-finance").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.sanction.reference").isString())
                .andExpect(jsonPath("$.data.stages[0].status").value("READY")).andExpect(jsonPath("$.data.paid").value(0));
        var batch = payments.create(List.of(stage.getId()));
        payments.validate(batch.id());
        payments.process(batch.id());
        var persistedPayment = payments.get(batch.id()).payments().getFirst();
        assertThat(persistedPayment.transactionReference()).isNotBlank();
        assertThat(persistedPayment.processedAt()).isNotNull();
        assertThat(disbursements.getPlan(plan.getId()).getPlanStatus()).isEqualTo(DisbursementStatus.COMPLETED);
        mvc.perform(get("/api/v1/notification-inbox").header("Authorization", financeSession).param("category", "PAYMENT_SUCCESS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].actionUrl").value("/officer/disbursements"));
        mvc.perform(get(root + "/beneficiary-finance").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.stages[0].status").value("DISBURSED"))
                .andExpect(jsonPath("$.data.paid").value(10000))
                .andExpect(jsonPath("$.data.utilization.totalDisbursed").value(10000));
        mvc.perform(get(root + "/beneficiary-finance").header("Authorization", other)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/beneficiaries/me/dashboard").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.submitted").value(1)).andExpect(jsonPath("$.data.disbursed").value(10000));
        String notice = value(mvc.perform(get("/api/v1/notifications").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].recipientPhone").doesNotExist()), "data", "0", "id");
        mvc.perform(patch("/api/v1/notifications/" + notice + "/read").header("Authorization", other)).andExpect(status().isForbidden());
        mvc.perform(patch("/api/v1/notifications/" + notice + "/read").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.readAt").isString());

        String inbox = "/api/v1/notification-inbox";
        mvc.perform(get(inbox).header("Authorization", session).param("category", "APPLICATION_SUBMITTED").param("size", "1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].actionUrl").value("/beneficiary/applications/" + id));
        String paymentNotice = value(mvc.perform(get(inbox).header("Authorization", session)
                        .param("category", "INTERNAL_PAYMENT_SUCCESS"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1)), "data", "content", "0", "id");
        mvc.perform(patch(inbox + "/" + paymentNotice + "/read").header("Authorization", other)).andExpect(status().isNotFound());
        mvc.perform(patch(inbox + "/read-all").header("Authorization", session)).andExpect(status().isOk());
        mvc.perform(get(inbox + "/unread-count").header("Authorization", session))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data").value(0));
        mvc.perform(get("/api/v1/operations").header("Authorization", session)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/audit/events").header("Authorization", session)).andExpect(status().isForbidden());

        String ticket = value(mvc.perform(post("/api/v1/support-tickets").header("Authorization", session)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of(
                        "subject", "Payment schedule question", "description", "Please confirm the stage date.",
                        "applicationId", id, "evidenceDocumentId", doc)))).andExpect(status().isCreated()), "data", "id");
        mvc.perform(get("/api/v1/support-tickets").header("Authorization", other)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get("/api/v1/operations").header("Authorization", adminSession))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data['Payment jobs'].SUCCESS").value(1));
        mvc.perform(get("/api/v1/audit/events").header("Authorization", adminSession)
                        .param("correlationId", "phase11-submission").param("action", "APPLICATION_SUBMITTED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].actorRole").value("BENEFICIARY"));

        var due = compliance.createRequirement(CreateComplianceRequirementRequest.builder()
                .applicationId(id).requirementType(ComplianceRequirementType.DOCUMENT_SUBMISSION)
                .description("Submit a follow-up report").dueDate(LocalDate.now()).build(), admin);
        reminders.processReminders();
        reminders.processReminders();
        mvc.perform(get(inbox).header("Authorization", session).param("category", "COMPLIANCE_DUE_TODAY"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        jdbc.update("update compliance_requirements set due_date=? where id=?", LocalDate.now().minusDays(30), due.getId());
        compliance.checkAndProcessOverdue();
        compliance.checkAndProcessOverdue();
        reminders.processReminders();
        reminders.processReminders();
        mvc.perform(get(inbox).header("Authorization", session).param("category", "COMPLIANCE_OVERDUE"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get(inbox).header("Authorization", districtSession).param("category", "COMPLIANCE_FLAG_ESCALATED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        compliance.waiveCompliance(due.getId(), "Evidence requirement no longer applies", admin);
        mvc.perform(get("/api/v1/audit/events").header("Authorization", adminSession).param("action", "NON_COMPLIANCE_FLAG_RESOLVED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));

        mvc.perform(post("/api/v1/support-tickets/" + ticket + "/resolve").header("Authorization", adminSession)
                .contentType(MediaType.APPLICATION_JSON).content("{\"reply\":\"The payment schedule is available in your tracker.\"}"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/support-tickets").header("Authorization", session)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].reply").isString());

        String changed = "updated-beneficiary-password";
        mvc.perform(post("/api/v1/auth/password").header("Authorization", session).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("currentPassword", PASSWORD, "newPassword", changed)))).andExpect(status().isOk());
        mvc.perform(get("/api/v1/notifications").header("Authorization", session)).andExpect(status().isUnauthorized());
        login(email, changed);
    }

    private ResultActions register(String email) throws Exception {
        return mvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("role", "ADMINISTRATOR", "password", PASSWORD, "profile",
                        Map.of("fullName", "Test Beneficiary", "email", email, "address", "5 Village Road",
                                "state", "Maharashtra", "district", "Pune", "phone", "+91-9876543210",
                                "aadhaarNumber", testAadhaar(), "dateOfBirth", "1990-01-01"))))).andExpect(status().isCreated());
    }

    private String testAadhaar() {
        return String.format(Locale.ROOT, "%012d",
                Math.floorMod(UUID.randomUUID().getLeastSignificantBits(), 1_000_000_000_000L));
    }

    private String login(String email, String password) throws Exception {
        return "Bearer " + value(mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("email", email, "password", password))))
                .andExpect(status().isOk()), "data", "accessToken");
    }

    private String value(ResultActions result, String... path) throws Exception {
        var node = json.readTree(result.andReturn().getResponse().getContentAsByteArray());
        for (String part : path) node = node.isArray() ? node.path(Integer.parseInt(part)) : node.path(part);
        return node.asText();
    }

    private ReportView report(UUID applicationId, AccountPrincipal field) {
        var task = SanctionTestCase.assign(tasks, applicationId, VerificationStage.FIELD_VERIFICATION, field);
        checklists.save(VerificationChecklistItem.builder().taskId(task.getId())
                .itemKey("eligibility-evidence").requirementName("Eligibility evidence")
                .mandatory(true).result(ChecklistResult.VERIFIED).updatedBy(field.officerId()).updatedAt(LocalDateTime.now()).build());
        verification.recordVisit(task.getId(), field, new VisitRequest(LocalDateTime.now().minusDays(1), "Applicant residence",
                VisitStatus.COMPLETED, "Evidence reviewed with applicant", true, true, null, null));
        return verification.submitReport(task.getId(), field, new ReportRequest(VerificationReportOutcome.VERIFIED,
                "Evidence reviewed with applicant", null, null, null, null, null, true));
    }
}
