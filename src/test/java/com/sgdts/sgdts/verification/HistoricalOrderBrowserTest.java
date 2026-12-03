package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.application.*;
import com.sgdts.sgdts.beneficiary.*;
import com.sgdts.sgdts.disbursement.*;
import com.sgdts.sgdts.scheme.*;
import com.sgdts.sgdts.security.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.*;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;
import java.util.concurrent.TimeUnit;
import static org.assertj.core.api.Assertions.*;

@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT, properties={
        "management.health.mail.enabled=false","server.address=127.0.0.1","spring.web.resources.static-locations=file:frontend/dist/"})
@Import(HistoricalOrderBrowserTest.BrowserRoutes.class)
@EnabledIfSystemProperty(named="sgdts.browser",matches="true")
class HistoricalOrderBrowserTest {
    @TestConfiguration static class BrowserRoutes implements WebMvcConfigurer {
        // Vite normally serves the public login shell. Only static SPA routes use this test chain.
        @Bean @org.springframework.core.annotation.Order(0)
        org.springframework.security.web.SecurityFilterChain frontendAssets(
                org.springframework.security.config.annotation.web.builders.HttpSecurity http) throws Exception {
            return http.securityMatcher("/","/login","/index.html","/assets/**","/admin/**","/officer/**")
                    .authorizeHttpRequests(rules -> rules.anyRequest().permitAll()).build();
        }

        @Override public void addViewControllers(ViewControllerRegistry routes) {
            for(String path:List.of("/login","/officer/**","/admin/**"))
                routes.addViewController(path).setViewName("forward:/index.html");
        }
    }
    @LocalServerPort int port;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwords;
    @Autowired OfficerProfileRepository profiles;
    @Autowired ApplicationRepository applications;
    @Autowired BeneficiaryRepository beneficiaries;
    @Autowired SchemeRepository schemes;
    @Autowired VerificationWorkflowRepository workflows;
    @Autowired VerificationTaskRepository tasks;
    @Autowired DisbursementPlanRepository plans;
    @Autowired SanctionOrderRepository orders;
    @Autowired org.springframework.jdbc.core.JdbcTemplate jdbc;

    @Test void reconcileAndPrintThroughTheThreeWorkspaces() throws Exception {
        String password=UUID.randomUUID().toString(), run=UUID.randomUUID().toString().substring(0,8);
        jdbc.update("insert into analytics_jurisdictions(id,state_code,district_code,state_name,district_name) values(?,?,?,?,?)",
                UUID.randomUUID(), "HB", "SRC", "Historical Browser State", "Historical Browser District");
        for(var role:List.of(SgdtsRole.ADMINISTRATOR,SgdtsRole.SANCTIONING_OFFICER,SgdtsRole.FINANCE_OFFICER,SgdtsRole.FIELD_OFFICER,SgdtsRole.FIELD_VERIFICATION_OFFICER,SgdtsRole.DISTRICT_OFFICER,SgdtsRole.AUDITOR)){
            String officer=(role==SgdtsRole.ADMINISTRATOR || role==SgdtsRole.AUDITOR)?null:role.name()+"-"+run;
            accounts.save(UserAccount.builder().email(role.name().toLowerCase()+"-"+run+"@example.test").role(role)
                    .officerId(officer).passwordHash(passwords.encode(password)).build());
            if(officer!=null) profiles.save(OfficerProfile.builder().officerId(officer).displayName(officer)
                    .officerType(switch(role){case FIELD_OFFICER -> OfficerType.FIELD_COORDINATOR; case FIELD_VERIFICATION_OFFICER -> OfficerType.FIELD_VERIFICATION; case DISTRICT_OFFICER -> OfficerType.DISTRICT_NODAL; case FINANCE_OFFICER -> OfficerType.FINANCE_SANCTION; default -> OfficerType.STATE_REVIEW;})
                    .stateCode("HB").districtCode("SRC").build());
        }
        var person=beneficiaries.save(Beneficiary.builder().fullName("Historical browser fixture").email(run+"@example.test")
                .phone("9999999999").address("Test ward").state("Historical Browser State")
                .district("Historical Browser District").dateOfBirth(LocalDate.of(1990,1,1)).build());
        var scheme=schemes.save(Scheme.builder().name("Browser fixture grant").minGrantAmount(BigDecimal.ONE).maxGrantAmount(new BigDecimal("50000")).build());
        var app=applications.save(GrantApplication.builder().referenceNumber("BROWSER-"+run).beneficiaryId(person.getId()).schemeId(scheme.getId())
                .status(ApplicationStatus.APPROVED).requestedAmount(new BigDecimal("48000")).submittedAt(LocalDateTime.now().minusMonths(2)).build());
        var wf=workflows.save(VerificationWorkflow.builder().applicationId(app.getId()).schemeId(scheme.getId())
                .status(TaskStatus.COMPLETED).stages(new ArrayList<>(List.of("INITIAL_REVIEW"))).finalDecision(Decision.APPROVE)
                .completedAt(LocalDateTime.now().minusDays(12).withNano(0)).build());
        tasks.save(VerificationTask.builder().applicationId(app.getId()).workflowId(wf.getId()).stage(VerificationStage.INITIAL_REVIEW)
                .status(TaskStatus.COMPLETED).decision(Decision.APPROVE).build());
        var plan=plans.save(DisbursementPlan.builder().applicationId(app.getId()).planStatus(DisbursementStatus.COMPLETED)
                .totalSanctionedAmount(new BigDecimal("36000.50")).build());
        var cmd=new ProcessBuilder("node","scripts/test-historical-order-browser.cjs",Integer.toString(port),run,
                LocalDate.now().minusDays(15).toString(),app.getId().toString()).redirectErrorStream(true)
                .redirectOutput(new java.io.File("target/historical-order-chrome.log"));
        cmd.environment().put("SGDTS_FIXTURE_PASSWORD",password);
        var child=cmd.start();
        try {
            assertThat(child.waitFor(150,TimeUnit.SECONDS)).as("browser completed").isTrue();
            assertThat(child.exitValue()).as("browser workflow exit code; see target/historical-order-chrome.log").isZero();
        } finally {if(child.isAlive())child.destroyForcibly();}
        var order=orders.findByApplicationId(app.getId()).orElseThrow();
        assertThat(order.getValidatedBy()).isEqualTo("FINANCE_OFFICER-"+run);
        assertThat(order.getSanctionedBy()).isEqualTo("Original issuing authority");
        assertThat(order.getRecordedBy()).isEqualTo("SANCTIONING_OFFICER-"+run);
        assertThat(workflows.findById(wf.getId()).orElseThrow().getCompletedAt()).isEqualTo(wf.getCompletedAt());
        assertThat(plans.findByApplicationId(app.getId()).orElseThrow().getId()).isEqualTo(plan.getId());
        assertThat(plans.findById(plan.getId()).orElseThrow().getPlanStatus()).isEqualTo(DisbursementStatus.COMPLETED);
    }
}
