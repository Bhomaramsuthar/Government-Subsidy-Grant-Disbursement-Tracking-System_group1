package com.sgdts.sgdts.security;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.profiles.active=local-setup", "server.address=127.0.0.1",
        "spring.datasource.url=jdbc:h2:mem:local_setup;DB_CLOSE_DELAY=-1"
})
@AutoConfigureMockMvc
class LocalAccountSetupIntegrationTest {
    @Autowired MockMvc mvc;

    @Test
    void localStaffCanCreateAccountsAndSignIn() throws Exception {
        mvc.perform(get("/api/v1/auth/local-setup"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.administrator").value(true));
        register("ADMIN", "local-admin@example.test");
        mvc.perform(get("/api/v1/auth/local-setup"))
                .andExpect(jsonPath("$.data.administrator").value(false));
        mvc.perform(post("/api/v1/auth/local-setup").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"workspace":"ADMIN","fullName":"Another Admin","email":"another@example.test","password":"test-local-password"}
                                """))
                .andExpect(status().isConflict());
        register("OFFICER", "local-officer@example.test");
        login("local-admin@example.test", "ADMINISTRATOR");
        login("local-officer@example.test", "FIELD_VERIFICATION_OFFICER");
    }

    private void register(String workspace, String email) throws Exception {
        mvc.perform(post("/api/v1/auth/local-setup").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"workspace":"%s","fullName":"Local User","email":"%s","password":"test-local-password"}
                                """.formatted(workspace, email)))
                .andExpect(status().isOk());
    }

    private void login(String email, String role) throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"email":"%s","password":"test-local-password"}
                                """.formatted(email)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.user.role").value(role));
    }
}
