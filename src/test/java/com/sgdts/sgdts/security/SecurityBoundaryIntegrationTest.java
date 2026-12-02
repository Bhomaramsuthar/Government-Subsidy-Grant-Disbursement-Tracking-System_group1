package com.sgdts.sgdts.security;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sgdts.sgdts.verification.*;
import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.application.ApplicationStatus;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = "sgdts.cors.allowed-origins=https://portal.example.test")
@AutoConfigureMockMvc
class SecurityBoundaryIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UserAccountRepository accounts;
    @Autowired UserSessionRepository sessions;
    @Autowired PasswordEncoder encoder;
    @Autowired VerificationTaskRepository tasks;
    @Autowired VerificationWorkflowRepository workflows;
    @Autowired ApplicationRepository applications;

    @BeforeEach void clean(){sessions.deleteAll();accounts.deleteAll();tasks.deleteAll();workflows.deleteAll();applications.deleteAll();}

    @Test void allowedCorsOriginCanPreflightWithBearerHeader() throws Exception {
        mvc.perform(options("/api/v1/verification/tasks")
                        .header("Origin", "https://portal.example.test")
                        .header("Access-Control-Request-Method", "GET")
                        .header("Access-Control-Request-Headers", "Authorization"))
                .andExpect(status().isOk())
                .andExpect(header().string("Access-Control-Allow-Origin", "https://portal.example.test"))
                .andExpect(header().doesNotExist("Access-Control-Allow-Credentials"));
        mvc.perform(options("/api/v1/verification/tasks")
                        .header("Origin", "https://untrusted.example.test")
                        .header("Access-Control-Request-Method", "GET"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("Access-Control-Allow-Origin"));
    }

    @Test void malformedLoginReturnsSafeClientErrorAndIsRateLimited() throws Exception {
        for (int attempt = 0; attempt < 16; attempt++) {
            var result = mvc.perform(post("/api/v1/auth/login")
                    .with(request -> {
                        request.setRemoteAddr("192.0.2.40");
                        return request;
                    })
                    .contentType(MediaType.APPLICATION_JSON).content("{"))
                    .andExpect(header().exists("X-Correlation-ID"));
            if (attempt < 15) {
                result.andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.message").value("Malformed request"));
            } else {
                result.andExpect(status().isTooManyRequests()).andExpect(header().exists("Retry-After"));
            }
        }
    }

    private String login(String email,String officerId,SgdtsRole role) throws Exception {
        accounts.save(UserAccount.builder().email(email).passwordHash(encoder.encode("test-password"))
                .role(role).officerId(officerId).active(true).build());
        String body=mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsBytes(new AuthController.LoginBody(email,"test-password"))))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        JsonNode token=json.readTree(body).path("data").path("accessToken");
        return token.asText();
    }

    @Test void missingTokenReturns401(){
        try { mvc.perform(get("/api/v1/verification/tasks")).andExpect(status().isUnauthorized()); }
        catch(Exception e){throw new AssertionError(e);}
    }

    @Test void invalidAndExpiredSessionsReturn401() throws Exception {
        mvc.perform(get("/api/v1/verification/tasks").header("Authorization","Bearer invalid-token"))
                .andExpect(status().isUnauthorized());
        UserAccount account=accounts.save(UserAccount.builder().email("expired@example.gov").passwordHash(encoder.encode("test-password"))
                .role(SgdtsRole.FIELD_VERIFICATION_OFFICER).officerId("OFFICER-EXPIRED").active(true).build());
        String token="expired-session-token";
        String hash=HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        sessions.save(UserSession.builder().userId(account.getId()).tokenHash(hash).expiresAt(LocalDateTime.now().minusMinutes(1)).build());
        mvc.perform(get("/api/v1/verification/tasks").header("Authorization","Bearer "+token))
                .andExpect(status().isUnauthorized());
    }

    @Test void beneficiaryRoleCannotReadOfficerQueue(){
        try {
            String token=login("beneficiary@example.gov",null,SgdtsRole.BENEFICIARY);
            mvc.perform(get("/api/v1/verification/tasks").header("Authorization","Bearer "+token))
                    .andExpect(status().isForbidden());
        } catch(Exception e){throw new AssertionError(e);}
    }

    @Test void officerCannotSpoofQueueIdentityAndOnlySeesOwnAssignedTasks() throws Exception {
        String token=login("field@example.gov","OFFICER-FIELD-A",SgdtsRole.FIELD_VERIFICATION_OFFICER);
        mvc.perform(get("/api/v1/verification/tasks").param("officerId","OFFICER-FIELD-B")
                        .header("Authorization","Bearer "+token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/verification/tasks").param("officerId","OFFICER-FIELD-A")
                        .header("Authorization","Bearer "+token))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/verification/tasks").param("size","101")
                        .header("Authorization","Bearer "+token))
                .andExpect(status().isBadRequest());
    }

    @Test void onlyAssignedOfficerCanRecordDecision() throws Exception {
        String ownToken=login("assigned@example.gov","OFFICER-FIELD-A",SgdtsRole.FIELD_VERIFICATION_OFFICER);
        String otherToken=login("other@example.gov","OFFICER-FIELD-B",SgdtsRole.FIELD_VERIFICATION_OFFICER);
        UUID applicationId=UUID.randomUUID();
        VerificationWorkflow workflow=workflows.save(VerificationWorkflow.builder().applicationId(applicationId)
                .schemeId(UUID.randomUUID()).stages(java.util.List.of("FIELD_VERIFICATION")).currentStageIndex(0)
                .status(TaskStatus.PENDING).build());
        VerificationTask task=tasks.save(VerificationTask.builder().workflowId(workflow.getId()).applicationId(applicationId)
                .stage(VerificationStage.FIELD_VERIFICATION).assignedOfficerId("OFFICER-FIELD-A")
                .assignedOfficerType(OfficerType.FIELD_VERIFICATION).status(TaskStatus.PENDING).build());
        String decision="{\"decision\":\"FLAG_FOR_REVIEW\",\"comments\":\"evidence needs review\",\"actorId\":\"OFFICER-FIELD-B\"}";
        mvc.perform(post("/api/v1/verification/tasks/"+task.getId()+"/decisions").contentType(MediaType.APPLICATION_JSON)
                        .content(decision).header("Authorization","Bearer "+otherToken))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/verification/tasks/"+task.getId()+"/decisions").contentType(MediaType.APPLICATION_JSON)
                        .content(decision).header("Authorization","Bearer "+ownToken))
                .andExpect(status().isOk());
    }

    @Test void beneficiaryCannotReadAnotherBeneficiaryApplicationOrDocuments() throws Exception {
        String token=login("citizen@example.gov",null,SgdtsRole.BENEFICIARY);
        GrantApplication app=applications.save(GrantApplication.builder().referenceNumber("APP-SEC-"+UUID.randomUUID())
                .beneficiaryId(UUID.randomUUID()).schemeId(UUID.randomUUID()).requestedAmount(new java.math.BigDecimal("100.00"))
                .status(ApplicationStatus.DRAFT).build());
        mvc.perform(get("/api/v1/applications/"+app.getId()).header("Authorization","Bearer "+token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/applications/"+app.getId()+"/documents").header("Authorization","Bearer "+token))
                .andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/applications/"+app.getId()+"/documents/"+UUID.randomUUID()+"/content")
                        .header("Authorization","Bearer "+token))
                .andExpect(status().isForbidden());
    }
}
