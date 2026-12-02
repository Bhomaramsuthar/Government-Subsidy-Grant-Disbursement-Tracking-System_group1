package com.sgdts.sgdts.security;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Creates the initial administrator only when explicit deployment credentials are supplied. */
@Component
@RequiredArgsConstructor
public class AdminAccountBootstrap implements ApplicationRunner {
    private final UserAccountRepository accounts;
    private final PasswordEncoder passwordEncoder;
    @Value("${sgdts.bootstrap.admin-email:}") private String email;
    @Value("${sgdts.bootstrap.admin-password:}") private String password;

    @Override @Transactional
    public void run(ApplicationArguments args) {
        if(email==null || email.isBlank() || password==null || password.length()<12) return;
        if(accounts.findByEmailIgnoreCase(email.trim()).isPresent()) return;
        accounts.save(UserAccount.builder().email(email.trim().toLowerCase())
                .passwordHash(passwordEncoder.encode(password)).role(SgdtsRole.ADMINISTRATOR).active(true).build());
    }
}
