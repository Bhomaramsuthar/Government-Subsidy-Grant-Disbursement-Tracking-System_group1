package com.sgdts.sgdts.security;

import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.verification.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admin/accounts")
@RequiredArgsConstructor
public class AccountProvisionController {
    private final UserAccountRepository accounts;
    private final UserSessionRepository sessions;
    private final OfficerProfileRepository profiles;
    private final PasswordEncoder encoder;
    private final OperationalAuditService audit;
    private final PasswordRecoveryService recovery;
    private final NamedParameterJdbcTemplate jdbc;

    private static final String ACCOUNTS = """
            from user_accounts a left join officer_profiles p on lower(p.officer_id) = lower(a.officer_id)
            """;

    @GetMapping
    public ApiResponse<PagedResponse<AccountView>> list(@RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="25") int size, @RequestParam(defaultValue="") String search,
            @RequestParam(required=false) SgdtsRole role, @RequestParam(required=false) AccountStatus status,
            @RequestParam(required=false) OfficerAvailability availability,
            @RequestParam(required=false) String state, @RequestParam(required=false) String district,
            @RequestParam(required=false) String department, @RequestParam(defaultValue="false") boolean overdue,
            @RequestParam(defaultValue="false") boolean assigned,
            @RequestParam(defaultValue="email") String sort) {
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("Invalid page or page size");
        String sortSql = switch (sort) {
            case "email" -> "a.email asc";
            case "recent" -> "a.created_at desc";
            default -> throw new BusinessException("Sort must be email or recent");
        };
        var where = new StringBuilder(" where 1=1");
        var params = new HashMap<String,Object>();
        if (!search.isBlank()) {
            where.append(" and (lower(a.email) like :search or lower(a.officer_id) like :search or lower(p.display_name) like :search)");
            params.put("search", "%" + search.trim().toLowerCase(Locale.ROOT) + "%");
        }
        filter(where, params, "a.role", "role", role == null ? null : role.name());
        filter(where, params, "p.availability", "availability", availability == null ? null : availability.name());
        filter(where, params, "upper(p.state_code)", "state", normalize(state));
        filter(where, params, "upper(p.district_code)", "district", normalize(district));
        filter(where, params, "upper(p.department)", "department", normalize(department));
        if (status != null) where.append(switch (status) {
            case ACTIVE -> " and a.active = true";
            case SUSPENDED -> " and a.active = false and a.pending_activation = false";
            case PENDING_ACTIVATION -> " and a.active = false and a.pending_activation = true";
        });
        if (overdue || assigned) {
            where.append("""
                     and exists (select 1 from verification_tasks t where lower(t.assigned_officer_id) = lower(a.officer_id)
                     and t.status not in ('COMPLETED','CANCELLED')
                    """);
            if (overdue) where.append(" and t.due_at < current_timestamp");
            where.append(')');
        }
        long total = jdbc.queryForObject("select count(*) " + ACCOUNTS + where, params, Long.class);
        var pageable = PageRequest.of(page, size);
        params.put("limit", size);
        params.put("offset", pageable.getOffset());
        var rows = jdbc.query("""
                select a.id, a.email, a.role, a.officer_id, a.active, a.pending_activation,
                       p.display_name, p.mobile, p.designation, p.department, p.availability,
                       p.state_code, p.district_code, p.block_code, p.supervisor_id, p.effective_from, p.effective_until
                """ + ACCOUNTS + where + " order by " + sortSql + ", a.id limit :limit offset :offset",
                params, (r, n) -> new AccountView(r.getObject("id", UUID.class), r.getString("email"),
                        SgdtsRole.valueOf(r.getString("role")), r.getString("officer_id"),
                        r.getBoolean("active") ? AccountStatus.ACTIVE : r.getBoolean("pending_activation")
                                ? AccountStatus.PENDING_ACTIVATION : AccountStatus.SUSPENDED,
                        r.getString("display_name"), r.getString("mobile"), r.getString("designation"),
                        r.getString("department"), r.getString("availability"), r.getString("state_code"),
                        r.getString("district_code"), r.getString("block_code"),
                        r.getObject("supervisor_id", UUID.class), r.getObject("effective_from", LocalDate.class),
                        r.getObject("effective_until", LocalDate.class)));
        return ApiResponse.success(PagedResponse.from(new PageImpl<>(rows, pageable, total)));
    }

    @GetMapping("/{id}")
    public ApiResponse<AccountView> detail(@PathVariable UUID id) {
        var account = accounts.findById(id).orElseThrow(() -> new NotFoundException("Account", id));
        return ApiResponse.success(view(account, profile(account).orElse(null)));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public ApiResponse<AccountView> create(@Valid @RequestBody CreateRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockAdministrators();
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        String staff = normalize(request.officerId());
        if (accounts.existsByEmailIgnoreCase(email)) throw new ConflictException("An account already exists for this email");
        if (accounts.findByOfficerIdIgnoreCase(staff).isPresent() || profiles.findByOfficerIdIgnoreCase(staff).isPresent())
            throw new ConflictException("Staff ID is already registered");
        // BCrypt has a 72-byte input limit.
        if (request.password()!=null) AuthService.validateNewPassword(request.password());
        var account = accounts.saveAndFlush(UserAccount.builder().email(email).officerId(staff)
                .role(request.profile().role()).passwordHash(encoder.encode(request.password()==null?AuthService.newToken():request.password()))
                .active(false).pendingActivation(true).build());
        var officer = OfficerProfile.builder().officerId(staff).build();
        audit.record(actor, "USER_CREATED", "USER_ACCOUNT", account.getId(), null, request.profile().reason(),
                "SUCCESS", "status=PENDING_ACTIVATION, role=" + account.getRole());
        updateProfile(account, officer, request.profile(), actor, true);
        if (request.password()==null) sendInvitation(account,request.profile().reason(),actor);
        return ApiResponse.success(view(account, officer));
    }

    @PostMapping("/{id}/invitation")
    @Transactional
    public ApiResponse<Void> invite(@PathVariable UUID id,@Valid @RequestBody InvitationRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        sendInvitation(lockAccount(id),request.reason(),actor);
        return ApiResponse.success("Invitation queued",null);
    }

    private void sendInvitation(UserAccount account,String reason,AccountPrincipal actor) {
        recovery.invite(account);
        audit.record(actor,"OFFICER_INVITATION_QUEUED","USER_ACCOUNT",account.getId(),null,reason,"SUCCESS",null);
    }

    @PutMapping("/{id}/officer")
    @Transactional
    public ApiResponse<AccountView> update(@PathVariable UUID id, @Valid @RequestBody ProfileRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockAdministrators();
        var account = lockAccount(id);
        officerType(account.getRole());
        var officer = profile(account).orElseGet(() -> OfficerProfile.builder().officerId(account.getOfficerId()).build());
        if (officer.getOfficerId() == null) throw new BusinessException("Officer account has no staff ID");
        updateProfile(account, officer, request, actor, officer.getId() == null);
        return ApiResponse.success(view(account, officer));
    }

    @PatchMapping("/{id}/status")
    @Transactional
    public ApiResponse<AccountView> status(@PathVariable UUID id, @Valid @RequestBody StatusRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        var admins = accounts.lockAdministrators();
        var account = lockAccount(id);
        var previous = account.accountStatus();
        var next = request.status();
        if (previous == next) return ApiResponse.success(view(account, profile(account).orElse(null)));
        if (id.equals(actor.id())) throw new BusinessException("You cannot change your own account status");
        if (next == AccountStatus.PENDING_ACTIVATION)
            throw new BusinessException("Pending activation is reserved for newly provisioned accounts");
        if (account.isInvitationRequired())
            throw new BusinessException("The officer must complete password setup before changing account status");
        if (account.getRole() == SgdtsRole.ADMINISTRATOR && previous == AccountStatus.ACTIVE
                && admins.stream().filter(UserAccount::isActive).count() <= 1)
            throw new BusinessException("At least one administrator must remain active");
        var officer = profile(account).orElse(null);
        if (next == AccountStatus.ACTIVE && isOfficer(account.getRole()) && officer == null)
            throw new BusinessException("An officer profile is required");
        if (next == AccountStatus.ACTIVE && account.getOfficerId() != null) {
            if (officer == null || !officer.isActive()) throw new BusinessException("An active officer profile is required");
            validateDistrict(officer.getStateCode(), officer.getDistrictCode());
            validateSupervisor(account.getId(), officer.getOfficerType(), officer.getStateCode(), officer.getDistrictCode(), officer.getSupervisorId());
        }
        if (next == AccountStatus.SUSPENDED) ensureNoReports(id);
        account.setActive(next == AccountStatus.ACTIVE);
        account.setPendingActivation(false);
        account.setPasswordResetHash(null);
        account.setPasswordResetRequestedAt(null);
        account.setPasswordResetExpiresAt(null);
        sessions.revokeAll(id, LocalDateTime.now());
        audit.record(actor, next == AccountStatus.SUSPENDED ? "USER_SUSPENDED" :
                previous == AccountStatus.SUSPENDED ? "USER_REACTIVATED" : "USER_ACTIVATED",
                "USER_ACCOUNT", id, null, request.reason(), "SUCCESS", previous + " -> " + next);
        return ApiResponse.success(view(account, officer));
    }

    @GetMapping("/{id}/workload")
    public ApiResponse<Map<String,Object>> workload(@PathVariable UUID id) {
        var account = accounts.findById(id).orElseThrow(() -> new NotFoundException("Account", id));
        if (account.getOfficerId() == null) throw new BusinessException("Workload is available for officers");
        return ApiResponse.success(jdbc.queryForMap("""
                select count(case when status not in ('COMPLETED','CANCELLED') then 1 end) as "pending",
                       count(case when status not in ('COMPLETED','CANCELLED') and due_at < current_timestamp then 1 end) as "overdue",
                       count(case when status = 'COMPLETED' then 1 end) as "completed"
                from verification_tasks where lower(assigned_officer_id) = lower(:staff)
                """, Map.of("staff", account.getOfficerId())));
    }

    @PatchMapping("/{id}/availability")
    @Transactional
    public ApiResponse<AccountView> availability(@PathVariable UUID id, @Valid @RequestBody AvailabilityRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        var account = lockAccount(id);
        var officer = profile(account).orElseThrow(() -> new NotFoundException("Officer profile", id));
        var previous = officer.getAvailability();
        if (previous != request.availability()) {
            officer.setAvailability(request.availability());
            audit.record(actor, "OFFICER_AVAILABILITY_CHANGED", "USER_ACCOUNT", id, null, request.reason(),
                    "SUCCESS", previous + " -> " + request.availability());
        }
        return ApiResponse.success(view(account, officer));
    }

    private void updateProfile(UserAccount account, OfficerProfile officer, ProfileRequest request,
            AccountPrincipal actor, boolean creating) {
        var oldRole = account.getRole();
        var type = officerType(request.role());
        if (type == OfficerType.FIELD_COORDINATOR && officer.getOfficerType() == OfficerType.BLOCK_PROGRAMME)
            type = OfficerType.BLOCK_PROGRAMME;
        var state = normalize(request.stateCode());
        var district = normalize(request.districtCode());
        validateDistrict(state, district);
        if (request.effectiveUntil()!=null && request.effectiveUntil().isBefore(request.effectiveFrom()))
            throw new BusinessException("End date must be on or after the start date");
        validateSupervisor(account.getId(), type, state, district, request.supervisorId());
        var before = jurisdiction(officer);
        var oldSupervisor = officer.getSupervisorId();
        var oldAvailability = officer.getAvailability();
        if (!creating && (oldRole != request.role() || !state.equalsIgnoreCase(officer.getStateCode())
                || !district.equalsIgnoreCase(officer.getDistrictCode()))) ensureNoReports(account.getId());
        if (!creating && (oldRole != request.role() || !before.equals(state + "/" + district + "/" + request.effectiveFrom()
                + "/" + officer.getEffectiveUntil()))) {
            if (activeCases(account.getOfficerId()) > 0)
                throw new BusinessException("Reassign open cases before changing role or jurisdiction");
            sessions.revokeAll(account.getId(), LocalDateTime.now());
        }
        officer.setOfficerType(type);
        officer.setDisplayName(request.displayName().trim());
        officer.setMobile(request.mobile());
        officer.setDesignation(request.designation());
        officer.setDepartment(request.department());
        officer.setStateCode(state);
        officer.setDistrictCode(district);
        if (!creating && !before.startsWith(state + "/" + district + "/")) officer.setBlockCode(null);
        officer.setSupervisorId(request.supervisorId());
        officer.setAvailability(request.availability());
        officer.setEffectiveFrom(request.effectiveFrom());
        officer.setEffectiveUntil(request.effectiveUntil());
        account.setRole(request.role());
        profiles.save(officer);
        record(actor, account, "OFFICER_PROFILE_UPDATED", request, null);
        if (creating || oldRole!=request.role() || !before.equals(jurisdiction(officer))) {
            savePrimaryAssignment(account,officer,request,actor);
            record(actor, account, "OFFICER_JURISDICTION_CHANGED", request, before + " -> " + jurisdiction(officer));
        }
        if (oldRole != request.role())
            record(actor, account, "USER_ROLE_CHANGED", request, oldRole + " -> " + request.role());
        if (!Objects.equals(oldSupervisor, request.supervisorId()))
            record(actor, account, "OFFICER_SUPERVISOR_CHANGED", request, oldSupervisor + " -> " + request.supervisorId());
        if (creating || oldAvailability != request.availability())
            record(actor, account, "OFFICER_AVAILABILITY_CHANGED", request, oldAvailability + " -> " + request.availability());
    }

    private void savePrimaryAssignment(UserAccount account,OfficerProfile officer,ProfileRequest request,AccountPrincipal actor) {
        var now=LocalDateTime.now();
        jdbc.getJdbcTemplate().update("""
                update officer_jurisdictions set superseded_at=? where account_id=? and primary_assignment=true and superseded_at is null
                """,now,account.getId());
        jdbc.getJdbcTemplate().update("""
                insert into officer_jurisdictions(id,account_id,district_id,role,assigned_by,reason,effective_from,effective_until,created_at,primary_assignment)
                select ?,?,id,?,?,?,?,?,?,true from analytics_jurisdictions
                where upper(trim(state_code))=? and upper(trim(district_code))=?
                """,UUID.randomUUID(),account.getId(),account.getRole().name(),actor.id(),request.reason(),
                officer.getEffectiveFrom(),officer.getEffectiveUntil(),now,officer.getStateCode(),officer.getDistrictCode());
    }

    private void validateDistrict(String state, String district) {
        if (state == null || district == null || jdbc.queryForObject("""
                select count(*) from analytics_jurisdictions
                where upper(trim(state_code))=:state and upper(trim(district_code))=:district and active=true
                """, Map.of("state", state, "district", district), Long.class) != 1)
            throw new BusinessException("Select a valid district within its state");
    }

    private void validateSupervisor(UUID id, OfficerType type, String state, String district, UUID supervisor) {
        if (supervisor == null) return;
        var visited = new HashSet<UUID>();
        visited.add(id);
        var current = supervisor;
        boolean direct = true;
        while (current != null) {
            if (!visited.add(current)) throw new BusinessException("Supervisor relationships cannot contain a cycle");
            var supervisorAccount = accounts.findById(current).filter(UserAccount::isActive)
                    .orElseThrow(() -> new BusinessException("Supervisor must have an active officer account"));
            var supervisorProfile = profile(supervisorAccount).filter(OfficerProfile::isActive)
                    .orElseThrow(() -> new BusinessException("Supervisor must have an active officer profile"));
            if (direct && (!state.equalsIgnoreCase(supervisorProfile.getStateCode())
                    || !validSupervisor(type, supervisorProfile.getOfficerType(), district.equalsIgnoreCase(supervisorProfile.getDistrictCode()))))
                throw new BusinessException("Supervisor role or jurisdiction does not match this officer");
            direct = false;
            current = supervisorProfile.getSupervisorId();
        }
    }

    private boolean validSupervisor(OfficerType officer, OfficerType supervisor, boolean sameDistrict) {
        return switch (officer) {
            case FIELD_VERIFICATION -> sameDistrict && supervisor == OfficerType.FIELD_COORDINATOR;
            case FIELD_COORDINATOR, BLOCK_PROGRAMME -> sameDistrict && supervisor == OfficerType.DISTRICT_NODAL;
            case DISTRICT_NODAL -> supervisor == OfficerType.STATE_REVIEW;
            default -> false;
        };
    }

    private void ensureNoReports(UUID accountId) {
        if (profiles.existsBySupervisorId(accountId))
            throw new BusinessException("Assign a new supervisor to direct reports first");
    }

    private long activeCases(String staff) {
        return jdbc.queryForObject("""
                select count(*) from verification_tasks
                where lower(assigned_officer_id)=lower(:staff) and status not in ('COMPLETED','CANCELLED')
                """, Map.of("staff", staff), Long.class);
    }

    private void record(AccountPrincipal actor, UserAccount account, String action, ProfileRequest request, String details) {
        audit.record(actor, action, "USER_ACCOUNT", account.getId(), null, request.reason(), "SUCCESS", details);
    }

    private static void filter(StringBuilder where, Map<String,Object> params, String column, String key, String value) {
        if (value == null || value.isBlank()) return;
        where.append(" and ").append(column).append(" = :").append(key);
        params.put(key, value);
    }

    private UserAccount lockAccount(UUID id) {
        return accounts.lockById(id).orElseThrow(() -> new NotFoundException("Account", id));
    }

    private Optional<OfficerProfile> profile(UserAccount account) {
        return account.getOfficerId() == null ? Optional.empty() : profiles.findByOfficerIdIgnoreCase(account.getOfficerId());
    }

    private static String normalize(String value) {
        return value == null ? null : value.trim().toUpperCase(Locale.ROOT);
    }

    private static String jurisdiction(OfficerProfile officer) {
        return officer.getStateCode() + "/" + officer.getDistrictCode() + "/" + officer.getEffectiveFrom() + "/" + officer.getEffectiveUntil();
    }

    private static OfficerType officerType(SgdtsRole role) {
        return switch (role) {
            case FIELD_OFFICER -> OfficerType.FIELD_COORDINATOR;
            case FIELD_VERIFICATION_OFFICER -> OfficerType.FIELD_VERIFICATION;
            case DISTRICT_OFFICER -> OfficerType.DISTRICT_NODAL;
            case SANCTIONING_OFFICER -> OfficerType.STATE_REVIEW;
            case FINANCE_OFFICER -> OfficerType.FINANCE_SANCTION;
            default -> throw new BusinessException("Select an operational officer role");
        };
    }

    private static boolean isOfficer(SgdtsRole role) {
        return role != SgdtsRole.ADMINISTRATOR && role != SgdtsRole.BENEFICIARY && role != SgdtsRole.AUDITOR;
    }

    private AccountView view(UserAccount a, OfficerProfile p) {
        if (p == null) return new AccountView(a.getId(), a.getEmail(), a.getRole(), a.getOfficerId(), a.accountStatus(),
                null, null, null, null, null, null, null, null, null, null, null);
        return new AccountView(a.getId(), a.getEmail(), a.getRole(), a.getOfficerId(), a.accountStatus(),
                p.getDisplayName(), p.getMobile(), p.getDesignation(), p.getDepartment(), p.getAvailability().name(),
                p.getStateCode(), p.getDistrictCode(), p.getBlockCode(), p.getSupervisorId(), p.getEffectiveFrom(),p.getEffectiveUntil());
    }

    public record CreateRequest(@NotBlank @Email @Size(max=254) String email,
            @Size(min=12,max=72) String password,
            @NotBlank @Pattern(regexp="[A-Za-z0-9_-]{1,100}") String officerId,
            @NotNull @Valid ProfileRequest profile) {}

    public record ProfileRequest(@NotNull SgdtsRole role, @NotBlank @Size(max=160) String displayName,
            @Size(max=32) String mobile, @Size(max=120) String designation, @Size(max=120) String department,
            @NotBlank @Size(max=3) String stateCode, @NotBlank @Size(max=8) String districtCode,
            UUID supervisorId, @NotNull OfficerAvailability availability, @NotNull LocalDate effectiveFrom, LocalDate effectiveUntil,
            @NotBlank @Size(min=8,max=500) String reason) {}

    public record StatusRequest(@NotNull AccountStatus status, @NotBlank @Size(min=8,max=500) String reason) {}
    public record InvitationRequest(@NotBlank @Size(min=8,max=500) String reason) {}

    public record AvailabilityRequest(@NotNull OfficerAvailability availability,
            @NotBlank @Size(min=8,max=500) String reason) {}

    public record AccountView(UUID id, String email, SgdtsRole role, String officerId, AccountStatus status,
            String displayName, String mobile, String designation, String department, String availability,
            String stateCode, String districtCode, String blockCode, UUID supervisorId, LocalDate effectiveFrom, LocalDate effectiveUntil) {}
}
