package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.scheme.Scheme;
import com.sgdts.sgdts.scheme.SchemeRepository;
import com.sgdts.sgdts.scheme.SchemeStatus;
import com.sgdts.sgdts.security.SgdtsRole;
import com.sgdts.sgdts.security.UserAccount;
import com.sgdts.sgdts.security.UserAccountRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.File;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "server.address=127.0.0.1", "spring.web.resources.static-locations=file:frontend/dist/",
        "spring.datasource.url=jdbc:h2:mem:phase9_browser;DB_CLOSE_DELAY=-1", "management.health.mail.enabled=false"})
@Import(BeneficiaryPortalBrowserTest.BrowserRoutes.class)
@EnabledIfSystemProperty(named = "sgdts.beneficiary.browser", matches = "true")
class BeneficiaryPortalBrowserTest {
    @TestConfiguration
    static class BrowserRoutes implements WebMvcConfigurer {
        @Bean
        @Order(0)
        SecurityFilterChain frontendAssets(HttpSecurity http) throws Exception {
            return http.securityMatcher("/", "/login", "/register", "/recover-password", "/index.html", "/assets/**", "/beneficiary/**", "/admin/**")
                    .authorizeHttpRequests(rules -> rules.anyRequest().permitAll()).build();
        }

        @Override
        public void addViewControllers(ViewControllerRegistry routes) {
            for (String path : List.of("/login", "/register", "/recover-password", "/beneficiary/**", "/admin/**")) {
                routes.addViewController(path).setViewName("forward:/index.html");
            }
        }
    }

    @LocalServerPort int port;
    @Autowired JdbcTemplate jdbc;
    @Autowired SchemeRepository schemes;
    @Autowired UserAccountRepository accounts;
    @Autowired PasswordEncoder passwords;

    @Test
    void registersAndNavigatesAgainstTheRunningBackend() throws Exception {
        jdbc.update("insert into analytics_jurisdictions(id,state_code,district_code,state_name,district_name) values(?,?,?,?,?)",
                UUID.randomUUID(), "MH", "PUN", "Maharashtra", "Pune");
        String scheme = "Browser equipment grant";
        schemes.save(Scheme.builder().name(scheme).status(SchemeStatus.ACTIVE)
                .minGrantAmount(BigDecimal.ONE).maxGrantAmount(BigDecimal.TEN).build());
        String email = "browser-" + UUID.randomUUID() + "@example.test";
        String adminEmail = "browser-admin-" + UUID.randomUUID() + "@example.test";
        String password = UUID.randomUUID().toString();
        accounts.save(UserAccount.builder().email(adminEmail).role(SgdtsRole.ADMINISTRATOR)
                .passwordHash(passwords.encode(password)).build());
        var command = new ProcessBuilder("node", "scripts/test-beneficiary-browser.cjs", Integer.toString(port), email, scheme, adminEmail)
                .redirectErrorStream(true).redirectOutput(new File("target/beneficiary-portal-browser.log"));
        command.environment().put("SGDTS_FIXTURE_PASSWORD", password);
        var browser = command.start();
        try {
            assertThat(browser.waitFor(120, TimeUnit.SECONDS)).as("browser finished").isTrue();
            assertThat(browser.exitValue()).as("browser result, see target/beneficiary-portal-browser.log").isZero();
        } finally {
            if (browser.isAlive()) browser.destroyForcibly();
        }
    }
}
