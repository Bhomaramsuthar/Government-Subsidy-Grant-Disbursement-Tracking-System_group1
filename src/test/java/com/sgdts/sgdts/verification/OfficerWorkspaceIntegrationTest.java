package com.sgdts.sgdts.verification;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sgdts.sgdts.application.*;
import com.sgdts.sgdts.beneficiary.Beneficiary;
import com.sgdts.sgdts.beneficiary.BeneficiaryRepository;
import com.sgdts.sgdts.scheme.*;
import com.sgdts.sgdts.security.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={"management.health.mail.enabled=false","sgdts.auth.recovery.from=test@example.gov",
        "sgdts.auth.recovery.page=https://example.gov/recover-password"})
@AutoConfigureMockMvc
class OfficerWorkspaceIntegrationTest {
    @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired PasswordEncoder encoder;
    @Autowired UserAccountRepository accounts; @Autowired UserSessionRepository sessions;
    @Autowired BeneficiaryRepository beneficiaries; @Autowired SchemeRepository schemes;
    @Autowired ApplicationRepository applications; @Autowired VerificationWorkflowRepository workflows;
    @Autowired VerificationTaskRepository tasks; @Autowired VerificationReportRepository reports;
    @Autowired VerificationChecklistRepository checklists; @Autowired FieldVisitRepository visits;
    @Autowired DistrictReviewRepository reviews; @Autowired VerificationAuditRepository audits;
    @Autowired OfficerProfileRepository profiles;
    @Autowired SanctionOrderRepository sanctionOrders;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    org.springframework.mail.javamail.JavaMailSender mail;

    @Test void localCoverageRequiresClassifiedCasesAndHonorsPeriods() throws Exception {
        String admin = "Bearer " + token(SgdtsRole.ADMINISTRATOR, null, null);
        String auditor = "Bearer " + token(SgdtsRole.AUDITOR, null, null);
        UUID district=UUID.randomUUID();
        jdbc.update("insert into analytics_jurisdictions(id,state_code,district_code,state_name,district_name) values(?,?,?,?,?)",
                district,"LX","LOC","Local Test State","Local Test District");
        String root="/api/v1/admin/jurisdictions/"+district+"/localities";
        String reason="Test recorded territorial assignment";
        String block=createdId(post(root),admin,Map.of("kind","BLOCK","code","BLK","name","Example Block","reason",reason));
        mvc.perform(post(root).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("kind","WARD","code","WRD","name","Invalid Ward","parentId",block,"reason",reason))))
                .andExpect(status().isUnprocessableEntity());
        String village=createdId(post(root),admin,Map.of("kind","VILLAGE","code","VLG","name","Example Village","parentId",block,"reason",reason));
        mvc.perform(get(root).header("Authorization",admin).param("parent",block))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].id").value(village));
        String staff="LOCAL-"+UUID.randomUUID();
        token(SgdtsRole.FIELD_VERIFICATION_OFFICER,staff,null);
        var officer=accounts.findByOfficerIdIgnoreCase(staff).orElseThrow();
        profiles.save(OfficerProfile.builder().officerId(staff).displayName("Local Officer")
                .stateCode("OO").districtCode("OTHER").officerType(OfficerType.FIELD_VERIFICATION)
                .effectiveFrom(LocalDate.of(2020,1,1)).build());
        String coverage="/api/v1/admin/accounts/"+officer.getId()+"/jurisdictions";
        mvc.perform(get(coverage).header("Authorization",auditor)).andExpect(status().isForbidden());
        var period=Map.of("districtId",district,"localityId",block,"effectiveFrom","2020-01-01","reason",reason);
        String id=createdId(post(coverage),admin,period);
        mvc.perform(post(coverage).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(period))).andExpect(status().isConflict());
        var work=createCase(null);
        jdbc.update("update beneficiaries set state=?,district=? where id=?","Local Test State","Local Test District",work.application().getBeneficiaryId());
        var task="/api/v1/verification/tasks/"+work.field().getId()+"/reassign";
        mvc.perform(post(task).header("Authorization",admin).param("officerId",staff).param("reason",reason))
                .andExpect(status().isUnprocessableEntity());
        String classify="/api/v1/admin/verification/applications/"+work.application().getId()+"/locality";
        mvc.perform(put(classify).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("localityId",village,"reason",reason))))
                .andExpect(status().isOk());
        mvc.perform(post(task).header("Authorization",admin).param("officerId",staff).param("reason",reason))
                .andExpect(status().isOk());
        var date=com.sgdts.sgdts.security.JurisdictionAssignmentsController.today().plusDays(1).toString();
        mvc.perform(patch(coverage+"/"+id+"/end").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("date",date,"reason",reason)))).andExpect(status().isOk());
        mvc.perform(get(coverage).header("Authorization",admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].effectiveUntil").value(date));
    }

    @Test void emailedInvitationRequiresOneTimePasswordSetupBeforeActivation() throws Exception {
        String admin="Bearer "+token(SgdtsRole.ADMINISTRATOR,null,null);
        String staff="INV-"+UUID.randomUUID();
        String email=staff.toLowerCase(Locale.ROOT)+"@example.gov";
        jdbc.update("insert into analytics_jurisdictions(id,state_code,district_code,state_name,district_name) values(?,?,?,?,?)",
                UUID.randomUUID(),"INV","INV","Invite State","Invite District");
        String root="/api/v1/admin/accounts";
        String reason="Provision new staff member";
        var profile=Map.of("displayName","Invited Officer","role","FIELD_VERIFICATION_OFFICER",
                "availability","AVAILABLE","stateCode","INV","districtCode","INV","effectiveFrom","2020-01-01","reason",reason);
        String response=mvc.perform(post(root).header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("email",email,"officerId",staff,"profile",profile))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String id=json.readTree(response).path("data").path("id").asText();
        mvc.perform(patch(root+"/"+id+"/status").header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("status","ACTIVE","reason",reason)))).andExpect(status().isUnprocessableEntity());
        var message=org.mockito.ArgumentCaptor.forClass(org.springframework.mail.SimpleMailMessage.class);
        org.mockito.Mockito.verify(mail,org.mockito.Mockito.timeout(5000)).send(message.capture());
        String rawToken=message.getValue().getText().split("#token=")[1].trim();
        byte[] reset=json.writeValueAsBytes(Map.of("token",rawToken,"password","new-private-password"));
        mvc.perform(post("/api/v1/auth/recovery/reset").contentType(MediaType.APPLICATION_JSON).content(reset))
                .andExpect(status().isOk());
        mvc.perform(post("/api/v1/auth/recovery/reset").contentType(MediaType.APPLICATION_JSON).content(reset))
                .andExpect(status().isUnprocessableEntity());
        changeStatus(root,id,admin,"ACTIVE",reason);
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(new AuthController.LoginBody(email,"new-private-password"))))
                .andExpect(status().isOk());
    }

    private String createdId(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                             String admin, Map<String,?> fields) throws Exception {
        String result=mvc.perform(request.header("Authorization",admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(fields))).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return json.readTree(result).path("data").asText();
    }

    @Test void administratorOnboardsActivatesAssignsAndSuspendsOfficer() throws Exception {
        String admin = "Bearer " + token(SgdtsRole.ADMINISTRATOR, null, null);
        String auditor = "Bearer " + token(SgdtsRole.AUDITOR, null, null);
        String beneficiary = "Bearer " + token(SgdtsRole.BENEFICIARY, null, UUID.randomUUID());
        String staff = "PHASE10-" + UUID.randomUUID();
        String email = staff.toLowerCase(Locale.ROOT) + "@example.gov";
        String root = "/api/v1/admin/accounts";
        String reason = "Operational onboarding and staffing review";
        jdbc.update("insert into analytics_jurisdictions(id,state_code,district_code,state_name,district_name) values(?,?,?,?,?)",
                UUID.randomUUID(), "EX", "EXD", "Example State", "Example District");
        token(SgdtsRole.FIELD_OFFICER, "PHASE10-COORD", null);
        UUID supervisor = accounts.findByOfficerIdIgnoreCase("PHASE10-COORD").orElseThrow().getId();
        profiles.save(OfficerProfile.builder().officerId("PHASE10-COORD").displayName("Supervisor")
                .stateCode("EX").districtCode("EXD").officerType(OfficerType.FIELD_COORDINATOR).build());
        var profile = new HashMap<String,Object>(Map.of(
                "displayName", "Phase Ten Officer", "role", "FIELD_VERIFICATION_OFFICER", "availability", "AVAILABLE",
                "stateCode", "EX", "districtCode", "EXD", "effectiveFrom", "2020-01-01", "reason", reason,
                "supervisorId", supervisor));
        var create = Map.of("email", email,"password","workspace-test-password","officerId",staff,"profile",profile);
        for (String unauthorized : List.of(auditor, beneficiary)) {
            mvc.perform(get(root).header("Authorization", unauthorized)).andExpect(status().isForbidden());
            mvc.perform(post(root).header("Authorization", unauthorized).contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsBytes(create))).andExpect(status().isForbidden());
            mvc.perform(patch("/api/v1/admin/jurisdictions/" + UUID.randomUUID() + "/active")
                    .header("Authorization", unauthorized)).andExpect(status().isForbidden());
            mvc.perform(get("/api/v1/admin/operations/configuration").header("Authorization", unauthorized))
                    .andExpect(status().isForbidden());
        }
        String created = mvc.perform(post(root).header("Authorization", admin).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(create))).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("PENDING_ACTIVATION"))
                .andExpect(jsonPath("$.data.supervisorId").value(supervisor.toString()))
                .andReturn().getResponse().getContentAsString();
        String id = json.readTree(created).path("data").path("id").asText();
        byte[] credentials = json.writeValueAsBytes(new AuthController.LoginBody(email,"workspace-test-password"));
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(get(root).header("Authorization", admin).param("status","PENDING_ACTIVATION").param("search",staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].passwordHash").doesNotExist());
        mvc.perform(get("/api/v1/admin/operations/metrics").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.users.pending").isNumber())
                .andExpect(jsonPath("$.data.activity").isArray()).andExpect(jsonPath("$.data.jurisdictions").isArray());
        var invalidDistrict = new HashMap<>(profile);
        invalidDistrict.put("districtCode", "INVALID");
        mvc.perform(put(root + "/" + id + "/officer").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(invalidDistrict)))
                .andExpect(status().isUnprocessableEntity());
        var selfSupervisor = new HashMap<>(profile);
        selfSupervisor.put("supervisorId", id);
        mvc.perform(put(root + "/" + id + "/officer").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(selfSupervisor)))
                .andExpect(status().isUnprocessableEntity());
        changeStatus(root, id, admin, "ACTIVE", reason);
        String loggedIn = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(credentials))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String officer = "Bearer " + json.readTree(loggedIn).path("data").path("accessToken").asText();
        mvc.perform(put(root + "/" + id + "/officer").header("Authorization", officer)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(profile))).andExpect(status().isForbidden());
        var work = createCase(null);
        String assignment = "/api/v1/verification/tasks/" + work.field().getId() + "/reassign";
        mvc.perform(post(assignment).header("Authorization", admin).param("officerId",staff).param("reason",reason))
                .andExpect(status().isOk());
        mvc.perform(get(root + "/" + id + "/workload").header("Authorization", admin))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.pending").value(1));
        mvc.perform(get(root).header("Authorization", admin).param("assigned","true").param("search",staff))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(patch(root + "/" + id + "/availability").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("availability", "ON_LEAVE", "reason", reason))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.availability").value("ON_LEAVE"));
        String otherAssignment = "/api/v1/verification/tasks/" + createCase(null).field().getId() + "/reassign";
        mvc.perform(post(otherAssignment).header("Authorization", admin).param("officerId",staff).param("reason",reason))
                .andExpect(status().isUnprocessableEntity());
        mvc.perform(post("/api/v1/officer/workspace/tasks/" + work.field().getId() + "/sanction-decisions")
                .header("Authorization", admin)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/officer/workspace/tasks/" + work.field().getId() + "/financial-validation")
                .header("Authorization", admin)).andExpect(status().isForbidden());
        changeStatus(root, id, admin, "SUSPENDED", reason);
        changeStatus(root, id, admin, "ACTIVE", reason);
        mvc.perform(get("/api/v1/officer/notifications").header("Authorization", officer)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/audit/USER_ACCOUNT/" + id).header("Authorization", auditor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[?(@.action == 'USER_SUSPENDED')]").isNotEmpty());
        mvc.perform(get("/api/v1/audit/VERIFICATION_TASK/" + work.field().getId()).header("Authorization", auditor))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].action").value("TASK_ASSIGNED"));
    }

    private void changeStatus(String root, String id, String admin, String status, String reason) throws Exception {
        mvc.perform(patch(root + "/" + id + "/status").header("Authorization", admin)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("status", status, "reason", reason))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(status));
    }

    private static final java.util.concurrent.atomic.AtomicInteger LOGIN_PEERS = new java.util.concurrent.atomic.AtomicInteger();

    private String token(SgdtsRole role,String officerId,UUID beneficiaryId) throws Exception {
        String email="workspace-"+UUID.randomUUID()+"@example.gov";
        accounts.save(UserAccount.builder().email(email).passwordHash(encoder.encode("workspace-test-password")).role(role).officerId(officerId).beneficiaryId(beneficiaryId).active(true).build());
        String peer = "192.0.2." + LOGIN_PEERS.incrementAndGet();
        String raw=mvc.perform(post("/api/v1/auth/login").with(request -> {
                    request.setRemoteAddr(peer);
                    return request;
                }).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(new AuthController.LoginBody(email,"workspace-test-password"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(raw).path("data").path("accessToken").asText();
    }
    private CaseRecord createCase(String fieldId) {
        Beneficiary beneficiary=beneficiaries.save(Beneficiary.builder().fullName("Meera Case Test").email(UUID.randomUUID()+"@example.gov").phone("9999999999").address("Test Ward 4").district("Example District").state("Example State").dateOfBirth(LocalDate.of(1988,1,2)).build());
        Scheme scheme=schemes.save(Scheme.builder().name("Workspace Scheme").minGrantAmount(new BigDecimal("1")).maxGrantAmount(new BigDecimal("100000")).build());
        GrantApplication app=applications.save(GrantApplication.builder().referenceNumber("APP-WORK-"+UUID.randomUUID()).beneficiaryId(beneficiary.getId()).schemeId(scheme.getId()).requestedAmount(new BigDecimal("12000")).status(ApplicationStatus.UNDER_VERIFICATION).submittedAt(LocalDateTime.now().minusDays(1)).build());
        VerificationWorkflow workflow=workflows.save(VerificationWorkflow.builder().applicationId(app.getId()).schemeId(scheme.getId()).stages(new ArrayList<>(List.of("FIELD_VERIFICATION","DISTRICT_REVIEW","SENIOR_APPROVAL"))).currentStageIndex(0).status(TaskStatus.PENDING).build());
        VerificationTask field=tasks.save(VerificationTask.builder().workflowId(workflow.getId()).applicationId(app.getId()).stage(VerificationStage.FIELD_VERIFICATION).status(TaskStatus.PENDING).assignedOfficerId(fieldId).assignedOfficerType(OfficerType.FIELD_VERIFICATION).assignedAt(LocalDateTime.now().minusHours(2)).dueAt(LocalDateTime.now().plusDays(2)).build());
        return new CaseRecord(app,workflow,field);
    }

    @Test void beneficiaryEvidenceReviewUpdatesRequirementAndInbox() throws Exception {
        String reviewerId = "FVO-EVIDENCE-" + UUID.randomUUID();
        CaseRecord record = createCase(reviewerId);
        UUID appId = record.application().getId();
        String citizen = "Bearer " + token(SgdtsRole.BENEFICIARY, null, record.application().getBeneficiaryId());
        String officer = "Bearer " + token(SgdtsRole.FIELD_VERIFICATION_OFFICER, reviewerId, null);
        String admin = "Bearer " + token(SgdtsRole.ADMINISTRATOR, null, null);
        String docPath = "/api/v1/applications/" + appId + "/documents";
        var requirement = Map.of("applicationId", appId, "requirementType", "DOCUMENT_SUBMISSION",
                "description", "Residence confirmation", "requiredDocumentTypes", "Residence proof",
                "dueDate", LocalDate.now().plusDays(3).toString());
        String created = mvc.perform(post("/api/v1/compliance").header("Authorization", admin)
                        .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(requirement)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        String reqPath = "/api/v1/compliance/" + json.readTree(created).at("/data/id").asText();
        byte[] bytes = "Residence confirmed in fixture ward.".getBytes(StandardCharsets.UTF_8);
        String uploaded = mvc.perform(multipart(docPath).file(new MockMultipartFile("file","residence.txt","text/plain",bytes))
                        .param("documentType","Residence proof").header("Authorization", citizen))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        String docId = json.readTree(uploaded).at("/data/id").asText();
        mvc.perform(post(reqPath + "/submit").header("Authorization", citizen).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("documentId", docId))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("SUBMITTED"));
        mvc.perform(get(docPath + "/" + docId + "/content").header("Authorization", officer))
                .andExpect(status().isOk()).andExpect(content().bytes(bytes));
        for (String step : List.of("UNDER_REVIEW", "VERIFIED")) {
            mvc.perform(post(docPath + "/" + docId + "/review").header("Authorization", officer)
                            .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(Map.of("status",step,"reason","Checked residence"))))
                    .andExpect(status().isOk());
        }
        mvc.perform(post(reqPath + "/verify").header("Authorization", officer).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(Map.of("approved",true,"remarks","Residence evidence verified"))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.verifiedBy").value(reviewerId));
        mvc.perform(get("/api/v1/notifications").param("applicationId", appId.toString()).header("Authorization", citizen))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data[0].templateCode").value("COMPLIANCE_VERIFIED"));
    }

    @Test void missingTokenAndWrongRoleAreRejectedForWorkspaceApi() throws Exception {
        CaseRecord c=createCase("FVO-A");
        mvc.perform(get("/api/v1/officer/workspace/tasks/"+c.field().getId())).andExpect(status().isUnauthorized());
        String beneficiary=token(SgdtsRole.BENEFICIARY,null,UUID.randomUUID());
        mvc.perform(get("/api/v1/officer/workspace/tasks/"+c.field().getId()).header("Authorization","Bearer "+beneficiary)).andExpect(status().isForbidden());
    }

    @Test void assignedOfficerCanLoadQueueAndDossierButAnotherOfficerCannot() throws Exception {
        String officer="FVO-A-"+UUID.randomUUID();CaseRecord c=createCase(officer);String own=token(SgdtsRole.FIELD_VERIFICATION_OFFICER,officer,null);String other=token(SgdtsRole.FIELD_VERIFICATION_OFFICER,"FVO-B-"+UUID.randomUUID(),null);
        mvc.perform(get("/api/v1/officer/workspace/tasks").header("Authorization","Bearer "+own)).andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1)).andExpect(jsonPath("$.data.content[0].beneficiaryName").value("Meera Case Test"));
        mvc.perform(get("/api/v1/officer/workspace/tasks").param("officerId","FVO-B").header("Authorization","Bearer "+own)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/officer/workspace/tasks/"+c.field().getId()).header("Authorization","Bearer "+own)).andExpect(status().isOk()).andExpect(jsonPath("$.data.beneficiaryName").value("Meera Case Test"));
        mvc.perform(get("/api/v1/officer/workspace/tasks/"+c.field().getId()).header("Authorization","Bearer "+other)).andExpect(status().isForbidden());
    }

    @Test void everyOfficerRoleSeesItsOwnDashboardQueueAndHistory() throws Exception {
        var roles = List.of(
                new RoleStage(SgdtsRole.FIELD_OFFICER, VerificationStage.INITIAL_REVIEW, OfficerType.FIELD_COORDINATOR),
                new RoleStage(SgdtsRole.FIELD_VERIFICATION_OFFICER, VerificationStage.FIELD_VERIFICATION, OfficerType.FIELD_VERIFICATION),
                new RoleStage(SgdtsRole.DISTRICT_OFFICER, VerificationStage.DISTRICT_REVIEW, OfficerType.DISTRICT_NODAL),
                new RoleStage(SgdtsRole.SANCTIONING_OFFICER, VerificationStage.SENIOR_APPROVAL, OfficerType.STATE_REVIEW),
                new RoleStage(SgdtsRole.FINANCE_OFFICER, VerificationStage.FINANCE_REVIEW, OfficerType.FINANCE_SANCTION));
        for (RoleStage role : roles) {
            String officerId = role.role().name() + "-" + UUID.randomUUID();
            CaseRecord c = createCase(null);
            VerificationTask task;
            if (role.role() == SgdtsRole.FIELD_VERIFICATION_OFFICER) {
                task = c.field();
                task.setAssignedOfficerId(officerId);
                task.setAssignedOfficerType(role.officerType());
                tasks.save(task);
            } else {
                task = tasks.save(VerificationTask.builder().workflowId(c.workflow().getId())
                        .applicationId(c.application().getId()).stage(role.stage()).status(TaskStatus.PENDING)
                        .assignedOfficerId(officerId).assignedOfficerType(role.officerType())
                        .assignedAt(LocalDateTime.now()).dueAt(LocalDateTime.now().plusDays(2)).build());
            }
            if (role.role() == SgdtsRole.FINANCE_OFFICER) {
                var beneficiary = beneficiaries.findById(c.application().getBeneficiaryId()).orElseThrow();
                var scheme = schemes.findById(c.application().getSchemeId()).orElseThrow();
                sanctionOrders.save(SanctionOrder.builder().applicationId(c.application().getId())
                        .taskId(task.getId()).orderReference("SO-" + UUID.randomUUID())
                        .applicationReference(c.application().getReferenceNumber()).beneficiaryName(beneficiary.getFullName())
                        .schemeName(scheme.getName()).sanctionedAmount(c.application().getRequestedAmount())
                        .sanctionedBy("TEST-ADMIN").sanctionedAt(LocalDateTime.now()).remarks("Test fixture")
                        .decision("APPROVED").resultingStatus("APPROVED").existingPlan(false).build());
            }
            String bearer = "Bearer " + token(role.role(), officerId, null);
            mvc.perform(get("/api/v1/officer/workspace/dashboard").header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.assignedApplications").value(1))
                    .andExpect(jsonPath("$.data.pendingTasks").value(1));
            mvc.perform(get("/api/v1/officer/workspace/tasks").header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[0].taskId").value(task.getId().toString()));
            mvc.perform(get("/api/v1/verification/history").header("Authorization", bearer))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[0].id").value(task.getId().toString()));
        }
    }

    @Test void mandatoryChecklistAndVisitAreRequiredAndReportIsImmutableAndFlowsToDistrict() throws Exception {
        CaseRecord c=createCase("FVO-REPORT");String admin=token(SgdtsRole.ADMINISTRATOR,null,null);String fvo=token(SgdtsRole.FIELD_VERIFICATION_OFFICER,"FVO-REPORT",null);
        String requirement="{\"requirementName\":\"Address verification\",\"description\":\"Confirm applicant residence\",\"instructions\":\"Compare submitted proof with local records\",\"mandatory\":true}";
        mvc.perform(put("/api/v1/admin/verification/tasks/"+c.field().getId()+"/checklist/ADDRESS").header("Authorization","Bearer "+admin).contentType(MediaType.APPLICATION_JSON).content(requirement)).andExpect(status().isOk());
        String report="{\"outcome\":\"VERIFIED\",\"findings\":\"Residence and application evidence checked\",\"officerDeclaration\":true}";
        mvc.perform(post("/api/v1/officer/workspace/tasks/"+c.field().getId()+"/reports").header("Authorization","Bearer "+fvo).contentType(MediaType.APPLICATION_JSON).content(report)).andExpect(status().isUnprocessableEntity());
        String visit="{\"scheduledAt\":\""+LocalDateTime.now().minusMinutes(20)+"\",\"location\":\"Example District, Ward 4\",\"status\":\"COMPLETED\",\"observations\":\"Applicant interviewed at recorded location\",\"beneficiaryAvailable\":true,\"documentsPhysicallyVerified\":true}";
        mvc.perform(post("/api/v1/officer/workspace/tasks/"+c.field().getId()+"/visits").header("Authorization","Bearer "+fvo).contentType(MediaType.APPLICATION_JSON).content(visit)).andExpect(status().isOk());
        String evidenceResponse=mvc.perform(multipart("/api/v1/officer/workspace/tasks/"+c.field().getId()+"/evidence").file(new MockMultipartFile("file","visit-notes.txt","text/plain","visit notes and observations".getBytes())).param("evidenceType","Visit observation").param("notes","Officer field notes").header("Authorization","Bearer "+fvo)).andExpect(status().isOk()).andExpect(jsonPath("$.data.fileName").value("visit-notes.txt")).andReturn().getResponse().getContentAsString();
        String evidenceId=json.readTree(evidenceResponse).path("data").path("id").asText();
        mvc.perform(get("/api/v1/officer/workspace/tasks/"+c.field().getId()+"/evidence/"+evidenceId+"/content").header("Authorization","Bearer "+fvo)).andExpect(status().isOk()).andExpect(content().string("visit notes and observations"));
        String result="{\"result\":\"VERIFIED\",\"officerRemarks\":\"Name and residence matched\",\"evidenceReference\":\""+evidenceId+"\"}";
        mvc.perform(put("/api/v1/officer/workspace/tasks/"+c.field().getId()+"/checklist/ADDRESS").header("Authorization","Bearer "+fvo).contentType(MediaType.APPLICATION_JSON).content(result)).andExpect(status().isOk());
        String reportWithEvidence="{\"outcome\":\"VERIFIED\",\"findings\":\"Residence and application evidence checked\",\"evidenceReferences\":\""+evidenceId+"\",\"officerDeclaration\":true}";
        String body=mvc.perform(post("/api/v1/officer/workspace/tasks/"+c.field().getId()+"/reports").header("Authorization","Bearer "+fvo).contentType(MediaType.APPLICATION_JSON).content(reportWithEvidence)).andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1)).andReturn().getResponse().getContentAsString();
        UUID reportId=UUID.fromString(json.readTree(body).path("data").path("id").asText());
        mvc.perform(post("/api/v1/officer/workspace/tasks/"+c.field().getId()+"/reports").header("Authorization","Bearer "+fvo).contentType(MediaType.APPLICATION_JSON).content(report)).andExpect(status().isConflict());
        VerificationTask district=tasks.findByWorkflowIdOrderByCreatedAtAsc(c.workflow().getId()).stream().filter(t->t.getStage()==VerificationStage.DISTRICT_REVIEW).findFirst().orElseThrow();
        assert district.getStatus()==TaskStatus.PENDING;
        String districtId="DIST-REVIEW-"+UUID.randomUUID();district.setAssignedOfficerId(districtId);district.setAssignedOfficerType(OfficerType.DISTRICT_NODAL);tasks.save(district);
        String districtToken=token(SgdtsRole.DISTRICT_OFFICER,districtId,null);
        mvc.perform(get("/api/v1/officer/workspace/tasks/"+district.getId()).header("Authorization","Bearer "+districtToken)).andExpect(status().isOk()).andExpect(jsonPath("$.data.reports[0].id").value(reportId.toString()));
        String reportEvidenceId=json.readTree(body).path("data").path("evidenceReferences").asText();
        mvc.perform(get("/api/v1/officer/workspace/tasks/"+c.field().getId()+"/evidence/"+reportEvidenceId+"/content").header("Authorization","Bearer "+districtToken)).andExpect(status().isOk()).andExpect(content().string("visit notes and observations"));
        String decision="{\"reportId\":\""+reportId+"\",\"action\":\"RECOMMEND_APPROVAL\",\"reason\":\"Evidence meets the district review criteria\"}";
        mvc.perform(post("/api/v1/officer/workspace/tasks/"+district.getId()+"/district-decisions").header("Authorization","Bearer "+districtToken).contentType(MediaType.APPLICATION_JSON).content(decision)).andExpect(status().isOk());
        assert reviews.findByApplicationIdOrderByRecordedAtDesc(c.application().getId()).size()==1;
        assert tasks.findByWorkflowIdOrderByCreatedAtAsc(c.workflow().getId()).stream().anyMatch(t->t.getStage()==VerificationStage.SENIOR_APPROVAL);
        assert audits.findByApplicationIdOrderByOccurredAtDesc(c.application().getId()).size()>=4;
    }

    @Test void officerCannotReviewOwnReportOrRequestAnotherOfficersIdentity() throws Exception {
        CaseRecord c=createCase("SAME-OFFICER");String token=token(SgdtsRole.FIELD_VERIFICATION_OFFICER,"SAME-OFFICER",null);
        mvc.perform(get("/api/v1/officer/workspace/tasks/"+c.field().getId()).param("officerId","OTHER").header("Authorization","Bearer "+token)).andExpect(status().isOk());
        VerificationReport r=reports.save(VerificationReport.builder().taskId(c.field().getId()).applicationId(c.application().getId()).beneficiaryId(c.application().getBeneficiaryId()).reportVersion(1).submittedBy("SAME-OFFICER").outcome(VerificationReportOutcome.VERIFIED).findings("checked").officerDeclaration(true).build());
        VerificationTask district=tasks.save(VerificationTask.builder().workflowId(c.workflow().getId()).applicationId(c.application().getId()).stage(VerificationStage.DISTRICT_REVIEW).status(TaskStatus.PENDING).assignedOfficerId("SAME-OFFICER").build());
        String jsonDecision="{\"reportId\":\""+r.getId()+"\",\"action\":\"RECOMMEND_APPROVAL\",\"reason\":\"Recommendation reason present\"}";
        String districtRoleToken=token(SgdtsRole.DISTRICT_OFFICER,"SAME-OFFICER",null);
        mvc.perform(post("/api/v1/officer/workspace/tasks/"+district.getId()+"/district-decisions").header("Authorization","Bearer "+districtRoleToken).contentType(MediaType.APPLICATION_JSON).content(jsonDecision)).andExpect(status().isForbidden());
    }

    @Test void fieldCoordinatorCanRouteOnlyToSameDistrictRegisteredFieldOfficerWithReason() throws Exception {
        CaseRecord c=createCase("COORD-A");
        VerificationTask initial=tasks.save(VerificationTask.builder().workflowId(c.workflow().getId()).applicationId(c.application().getId()).stage(VerificationStage.INITIAL_REVIEW).status(TaskStatus.COMPLETED).assignedOfficerId("COORD-A").assignedOfficerType(OfficerType.FIELD_COORDINATOR).decision(Decision.APPROVE).completedAt(LocalDateTime.now()).build());
        c.field().setAssignedOfficerId(null);tasks.save(c.field());
        accounts.save(UserAccount.builder().email("coord-"+UUID.randomUUID()+"@example.gov").passwordHash(encoder.encode("workspace-test-password")).role(SgdtsRole.FIELD_OFFICER).officerId("COORD-A").active(true).build());
        String targetId="FVO-TARGET-"+UUID.randomUUID();accounts.save(UserAccount.builder().email("fvo-"+UUID.randomUUID()+"@example.gov").passwordHash(encoder.encode("workspace-test-password")).role(SgdtsRole.FIELD_VERIFICATION_OFFICER).officerId(targetId).active(true).build());
        profiles.save(OfficerProfile.builder().officerId("COORD-A").displayName("Coordinator A").officerType(OfficerType.FIELD_COORDINATOR).stateCode("ST1").districtCode("DIST1").active(true).build());
        profiles.save(OfficerProfile.builder().officerId(targetId).displayName("Target FVO").officerType(OfficerType.FIELD_VERIFICATION).stateCode("ST1").districtCode("DIST1").active(true).build());
        String coordinator=token(SgdtsRole.FIELD_OFFICER,"COORD-A",null);
        mvc.perform(post("/api/v1/verification/tasks/"+c.field().getId()+"/reassign").param("officerId",targetId).param("reason","Local casework assignment").header("Authorization","Bearer "+coordinator)).andExpect(status().isOk()).andExpect(jsonPath("$.data.assignedOfficerId").value(targetId));
        assert audits.findByApplicationIdOrderByOccurredAtDesc(c.application().getId()).stream().anyMatch(e->e.getAction().equals("TASK_ASSIGNED")&&e.getReason().equals("Local casework assignment"));
    }

    @Test void fieldCoordinatorCannotRouteAcrossDistrictOrWithoutReason() throws Exception {
        CaseRecord c=createCase("COORD-B");
        tasks.save(VerificationTask.builder().workflowId(c.workflow().getId()).applicationId(c.application().getId()).stage(VerificationStage.INITIAL_REVIEW).status(TaskStatus.COMPLETED).assignedOfficerId("COORD-B").assignedOfficerType(OfficerType.FIELD_COORDINATOR).decision(Decision.APPROVE).completedAt(LocalDateTime.now()).build());
        c.field().setAssignedOfficerId(null);tasks.save(c.field());
        String targetId="FVO-OTHER-"+UUID.randomUUID();accounts.save(UserAccount.builder().email("other-fvo-"+UUID.randomUUID()+"@example.gov").passwordHash(encoder.encode("workspace-test-password")).role(SgdtsRole.FIELD_VERIFICATION_OFFICER).officerId(targetId).active(true).build());
        profiles.save(OfficerProfile.builder().officerId("COORD-B").displayName("Coordinator B").officerType(OfficerType.FIELD_COORDINATOR).stateCode("ST1").districtCode("DIST1").active(true).build());
        profiles.save(OfficerProfile.builder().officerId(targetId).displayName("Other FVO").officerType(OfficerType.FIELD_VERIFICATION).stateCode("ST1").districtCode("DIST2").active(true).build());
        String coordinator=token(SgdtsRole.FIELD_OFFICER,"COORD-B",null);
        mvc.perform(post("/api/v1/verification/tasks/"+c.field().getId()+"/reassign").param("officerId",targetId).param("reason","Local casework assignment").header("Authorization","Bearer "+coordinator)).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/verification/tasks/"+c.field().getId()+"/reassign").param("officerId",targetId).param("reason","short").header("Authorization","Bearer "+coordinator)).andExpect(status().isUnprocessableEntity());
        assert tasks.findById(c.field().getId()).orElseThrow().getAssignedOfficerId()==null;
    }
    private record CaseRecord(GrantApplication application,VerificationWorkflow workflow,VerificationTask field){}
    private record RoleStage(SgdtsRole role,VerificationStage stage,OfficerType officerType){}
}
