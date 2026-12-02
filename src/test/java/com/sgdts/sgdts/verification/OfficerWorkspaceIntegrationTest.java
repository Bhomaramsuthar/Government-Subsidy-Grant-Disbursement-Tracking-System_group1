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

@SpringBootTest @AutoConfigureMockMvc
class OfficerWorkspaceIntegrationTest {
    @Autowired MockMvc mvc; @Autowired ObjectMapper json; @Autowired PasswordEncoder encoder;
    @Autowired UserAccountRepository accounts; @Autowired UserSessionRepository sessions;
    @Autowired BeneficiaryRepository beneficiaries; @Autowired SchemeRepository schemes;
    @Autowired ApplicationRepository applications; @Autowired VerificationWorkflowRepository workflows;
    @Autowired VerificationTaskRepository tasks; @Autowired VerificationReportRepository reports;
    @Autowired VerificationChecklistRepository checklists; @Autowired FieldVisitRepository visits;
    @Autowired DistrictReviewRepository reviews; @Autowired VerificationAuditRepository audits;
    @Autowired OfficerProfileRepository profiles;

    private String token(SgdtsRole role,String officerId,UUID beneficiaryId) throws Exception {
        String email="workspace-"+UUID.randomUUID()+"@example.gov";
        accounts.save(UserAccount.builder().email(email).passwordHash(encoder.encode("workspace-test-password")).role(role).officerId(officerId).beneficiaryId(beneficiaryId).active(true).build());
        String raw=mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(new AuthController.LoginBody(email,"workspace-test-password"))))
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
}
