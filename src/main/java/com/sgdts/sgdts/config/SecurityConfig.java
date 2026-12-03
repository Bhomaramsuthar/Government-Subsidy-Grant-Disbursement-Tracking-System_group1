package com.sgdts.sgdts.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.http.HttpMethod;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.security.AuthService;
import com.sgdts.sgdts.security.SessionAuthenticationFilter;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.filter.CorsFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    public PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(12); }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, AuthService authService, ObjectMapper objectMapper) throws Exception {
        AuthenticationEntryPoint unauthorized=(request,response,error)->{
            response.setStatus(401); response.setContentType("application/json");
            objectMapper.writeValue(response.getOutputStream(),ApiResponse.error("Authentication is required or the session is invalid"));
        };
        AccessDeniedHandler forbidden=(request,response,error)->{
            response.setStatus(403); response.setContentType("application/json");
            objectMapper.writeValue(response.getOutputStream(),ApiResponse.error("You are not authorized to perform this action"));
        };
        http
            .cors(Customizer.withDefaults())
            .csrf(AbstractHttpConfigurer::disable)
            .headers(headers -> headers
                .contentSecurityPolicy(csp -> csp.policyDirectives("default-src 'none'; frame-ancestors 'none'"))
                .referrerPolicy(policy -> policy.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.NO_REFERRER)))
            .sessionManagement(session ->
                session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/v1/auth/login", "/api/v1/auth/register",
                        "/api/v1/auth/recovery/request", "/api/v1/auth/recovery/reset", "/api/v1/auth/administrator-setup", "/api/v1/auth/local-setup").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/v1/jurisdictions", "/api/v1/auth/recovery", "/api/v1/auth/administrator-setup", "/api/v1/auth/local-setup").permitAll()
                .requestMatchers("/actuator/health/operations", "/actuator/health/operations/**").hasAnyRole("ADMINISTRATOR", "AUDITOR")
                .requestMatchers("/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness").permitAll()
                .requestMatchers("/actuator/**").hasAnyRole("ADMINISTRATOR", "AUDITOR")
                .requestMatchers("/api/v1/admin/accounts/**").hasRole("ADMINISTRATOR")
                .requestMatchers("/api/v1/admin/jurisdictions/**", "/api/v1/admin/operations/**").hasRole("ADMINISTRATOR")
                .requestMatchers("/api/v1/admin/officer-profiles/**").hasRole("ADMINISTRATOR")
                .requestMatchers("/api/v1/admin/verification/**").hasRole("ADMINISTRATOR")
                .requestMatchers(HttpMethod.POST,"/api/v1/schemes", "/api/v1/schemes/*/activate", "/api/v1/schemes/*/deactivate").hasRole("ADMINISTRATOR")
                .requestMatchers(HttpMethod.GET,"/api/v1/schemes/*/routing-rules")
                    .hasAnyRole("ADMINISTRATOR","AUDITOR","FIELD_OFFICER","FIELD_VERIFICATION_OFFICER","DISTRICT_OFFICER","SANCTIONING_OFFICER","FINANCE_OFFICER")
                .requestMatchers(HttpMethod.PUT,"/api/v1/schemes/**").hasRole("ADMINISTRATOR")
                .requestMatchers(HttpMethod.POST,"/api/v1/applications/*/eligibility-assessment").hasRole("ADMINISTRATOR")
                .requestMatchers(HttpMethod.POST,"/api/v1/officer/workspace/tasks/*/sanction-decisions").hasRole("SANCTIONING_OFFICER")
                .requestMatchers(HttpMethod.POST,"/api/v1/officer/workspace/tasks/*/financial-validation").hasRole("FINANCE_OFFICER")
                .requestMatchers("/api/v1/officer/workspace/**", "/api/v1/officer/notifications/**")
                    .hasAnyRole("FIELD_OFFICER","FIELD_VERIFICATION_OFFICER","DISTRICT_OFFICER","SANCTIONING_OFFICER","FINANCE_OFFICER")
                .requestMatchers(HttpMethod.POST,"/api/v1/verification/tasks/*/reassign").hasAnyRole("ADMINISTRATOR","FIELD_OFFICER")
                .requestMatchers("/api/v1/verification/tasks/**", "/api/v1/verification/history")
                    .hasAnyRole("FIELD_OFFICER","FIELD_VERIFICATION_OFFICER","DISTRICT_OFFICER","SANCTIONING_OFFICER","FINANCE_OFFICER")
                .requestMatchers(HttpMethod.POST,"/api/v1/verification/workflows/**")
                    .hasRole("ADMINISTRATOR")
                .requestMatchers(HttpMethod.GET,"/api/v1/verification/workflows/**", "/api/v1/applications/*/workflow")
                    .hasAnyRole("ADMINISTRATOR","FIELD_OFFICER","FIELD_VERIFICATION_OFFICER","DISTRICT_OFFICER","SANCTIONING_OFFICER","FINANCE_OFFICER","AUDITOR")
                .requestMatchers(HttpMethod.GET,"/api/v1/payment-batches/**", "/api/v1/payment-jobs/**", "/api/v1/disbursement-plans/**", "/api/v1/disbursement-stages/**", "/api/v1/applications/*/disbursement-plan")
                    .hasAnyRole("FINANCE_OFFICER","AUDITOR","ADMINISTRATOR")
                .requestMatchers("/api/v1/payment-batches/**", "/api/v1/payment-jobs/**", "/api/v1/disbursement-plans/**", "/api/v1/disbursement-stages/**")
                    .hasRole("FINANCE_OFFICER")
                .anyRequest().authenticated()
            )
            .exceptionHandling(exceptions->exceptions.authenticationEntryPoint(unauthorized).accessDeniedHandler(forbidden))
            .addFilterAfter(new ApiRateLimitFilter(objectMapper), CorsFilter.class)
            .addFilterBefore(new SessionAuthenticationFilter(authService), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(@Value("${sgdts.cors.allowed-origins:}") List<String> origins) {
        CorsConfiguration configuration = new CorsConfiguration();
        if (origins.stream().anyMatch(origin -> origin.contains("*"))) {
            throw new IllegalArgumentException("CORS requires explicit origins");
        }
        configuration.setAllowedOrigins(origins);
        configuration.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "PATCH", "OPTIONS"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type", "X-Correlation-ID"));
        configuration.setExposedHeaders(List.of("X-Correlation-ID", "Retry-After", "Content-Disposition"));
        configuration.setAllowCredentials(false);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }
}
