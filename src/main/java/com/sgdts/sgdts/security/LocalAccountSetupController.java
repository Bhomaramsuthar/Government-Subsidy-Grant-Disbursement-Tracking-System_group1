package com.sgdts.sgdts.security;

import com.sgdts.sgdts.common.ApiResponse;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.ConflictException;
import com.sgdts.sgdts.verification.OfficerAvailability;
import com.sgdts.sgdts.verification.OfficerProfile;
import com.sgdts.sgdts.verification.OfficerProfileRepository;
import com.sgdts.sgdts.verification.OfficerType;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Locale;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@Profile("local-setup & !prod")
@RequestMapping("/api/v1/auth/local-setup")
public class LocalAccountSetupController {
    private final UserAccountRepository accounts;
    private final LocalAccountSetupService setup;

    public LocalAccountSetupController(UserAccountRepository accounts, LocalAccountSetupService setup,
            @Value("${server.address:}") String address) {
        if (!isLoopback(address)) throw new IllegalStateException("Local account setup requires a loopback server address");
        this.accounts = accounts;
        this.setup = setup;
    }

    @GetMapping
    public ApiResponse<Availability> status(HttpServletRequest request) {
        boolean local = isLoopback(request.getRemoteAddr());
        return ApiResponse.success(new Availability(local && !accounts.existsByRole(SgdtsRole.ADMINISTRATOR), local));
    }

    @PostMapping
    public synchronized ApiResponse<Void> create(@Valid @RequestBody Registration registration, HttpServletRequest request) {
        if (!isLoopback(request.getRemoteAddr())) throw new BusinessException("Local account setup is unavailable.");
        try {
            setup.create(registration);
        } catch (DataIntegrityViolationException conflict) {
            throw new ConflictException("An account already exists for this email.");
        }
        return ApiResponse.success("Account created.", null);
    }

    private static boolean isLoopback(String address) {
        if (address.isBlank()) return false;
        try { return InetAddress.getByName(address).isLoopbackAddress(); }
        catch (UnknownHostException invalid) { return false; }
    }

    public enum Workspace { ADMIN, OFFICER }
    public record Availability(boolean administrator, boolean officer) {}
    public record Registration(@NotNull Workspace workspace, @NotBlank @Size(max = 160) String fullName,
            @NotBlank @Email @Size(max = 254) String email, @NotBlank @Size(max = 72) String password) {}
}

@Service
@Profile("local-setup & !prod")
class LocalAccountSetupService {
    private final UserAccountRepository accounts;
    private final OfficerProfileRepository officers;
    private final PasswordEncoder encoder;

    LocalAccountSetupService(UserAccountRepository accounts, OfficerProfileRepository officers, PasswordEncoder encoder) {
        this.accounts = accounts;
        this.officers = officers;
        this.encoder = encoder;
    }

    @Transactional
    public void create(LocalAccountSetupController.Registration registration) {
        boolean administrator = registration.workspace() == LocalAccountSetupController.Workspace.ADMIN;
        if (administrator && accounts.existsByRole(SgdtsRole.ADMINISTRATOR)) {
            throw new ConflictException("An administrator account already exists. Sign in with that account.");
        }
        AuthService.validateNewPassword(registration.password());
        String email = registration.email().strip().toLowerCase(Locale.ROOT);
        if (accounts.existsByEmailIgnoreCase(email)) throw new ConflictException("An account already exists for this email.");
        String name = registration.fullName().strip();
        String officerId = administrator ? null : "FIELD-" + UUID.randomUUID();
        accounts.saveAndFlush(UserAccount.builder().email(email).displayName(name)
                .passwordHash(encoder.encode(registration.password())).officerId(officerId)
                .role(administrator ? SgdtsRole.ADMINISTRATOR : SgdtsRole.FIELD_VERIFICATION_OFFICER).build());
        if (!administrator) {
            officers.save(OfficerProfile.builder().officerId(officerId).displayName(name)
                    .officerType(OfficerType.FIELD_VERIFICATION).stateCode("").districtCode("")
                    .availability(OfficerAvailability.INACTIVE).build());
        }
    }
}
