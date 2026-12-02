package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.security.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/v1/admin/jurisdictions")
@RequiredArgsConstructor
public class AdminJurisdictionController {
    private final JdbcTemplate jdbc;
    private final UserAccountRepository accounts;
    private final OperationalAuditService audit;

    @GetMapping("/states")
    public ApiResponse<List<State>> states() {
        return ApiResponse.success(jdbc.query("""
                select upper(trim(state_code)), min(state_name) from analytics_jurisdictions
                group by upper(trim(state_code)) order by min(state_name)
                """, (r,n) -> new State(r.getString(1), r.getString(2))));
    }

    @GetMapping
    public ApiResponse<List<District>> districts(@RequestParam String state,
            @RequestParam(defaultValue="false") boolean includeInactive,
            @RequestParam(defaultValue="") String search,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="100") int size) {
        if (page < 0 || size < 1 || size > 100) throw new BusinessException("Invalid page or page size");
        return ApiResponse.success(jdbc.query("""
                select id,state_code,district_code,state_name,district_name,active from analytics_jurisdictions
                where upper(trim(state_code))=? and (active=true or ?=true)
                  and (lower(district_name) like ? or lower(district_code) like ?)
                order by district_name,id limit ? offset ?
                """, (r,n) -> new District(r.getObject(1,UUID.class), r.getString(2).trim().toUpperCase(Locale.ROOT),
                r.getString(3).trim().toUpperCase(Locale.ROOT), r.getString(4), r.getString(5), r.getBoolean(6)),
                code(state), includeInactive, pattern(search), pattern(search), size, ((long) page)*size));
    }

    @PostMapping
    @Transactional
    public ApiResponse<UUID> create(@Valid @RequestBody DistrictRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockAdministrators();
        String state = code(request.stateCode());
        String district = code(request.districtCode());
        String stateName = request.stateName().trim();
        String districtName = request.districtName().trim();
        if (jdbc.queryForObject("""
                select count(*) from analytics_jurisdictions where upper(trim(state_code))=?
                  and (upper(trim(district_code))=? or lower(trim(district_name))=lower(?))
                """, Long.class, state, district, districtName) > 0)
            throw new ConflictException("District code or name is already registered in this state");
        if (jdbc.queryForObject("""
                select count(*) from analytics_jurisdictions where
                  (upper(trim(state_code))=? and lower(trim(state_name))<>lower(?))
                  or (upper(trim(state_code))<>? and lower(trim(state_name))=lower(?))
                """, Long.class, state, stateName, state, stateName) > 0)
            throw new BusinessException("State code and name must match the existing state");
        UUID id = UUID.randomUUID();
        jdbc.update("insert into analytics_jurisdictions(id,state_code,district_code,state_name,district_name,active) values(?,?,?,?,?,true)",
                id,state,district,stateName,districtName);
        audit.record(actor,"JURISDICTION_CREATED","JURISDICTION",id,null,request.reason(),"SUCCESS",state+"/"+district);
        return ApiResponse.success(id);
    }

    @PatchMapping("/{id}/active")
    @Transactional
    public ApiResponse<Boolean> changeStatus(@PathVariable UUID id, @Valid @RequestBody ActiveRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockAdministrators();
        var rows = jdbc.query("select state_code,district_code,active from analytics_jurisdictions where id=?",
                (r,n) -> new District(id,code(r.getString(1)),code(r.getString(2)),null,null,r.getBoolean(3)),id);
        if (rows.isEmpty()) throw new NotFoundException("Jurisdiction", id);
        var district = rows.getFirst();
        if (district.active() == request.active()) return ApiResponse.success(request.active());
        if (!request.active() && jdbc.queryForObject("""
                select count(*) from officer_profiles where upper(state_code)=? and upper(district_code)=?
                """, Long.class,district.stateCode(),district.districtCode()) > 0)
            throw new BusinessException("Move officers out of this district before deactivating it");
        if (!request.active() && (jdbc.queryForObject("select count(*) from jurisdiction_nodes where district_id=? and active=true",Long.class,id)>0
                || jdbc.queryForObject("""
                    select count(*) from officer_jurisdictions where district_id=? and superseded_at is null
                    and (effective_until is null or effective_until>=?)
                    """,Long.class,id,JurisdictionAssignmentsController.today())>0))
            throw new BusinessException("Deactivate localities and end current or scheduled officer assignments first");
        jdbc.update("update analytics_jurisdictions set active=? where id=?",request.active(),id);
        audit.record(actor,"JURISDICTION_STATUS_CHANGED","JURISDICTION",id,null,request.reason(),"SUCCESS",
                district.active()+" -> "+request.active());
        return ApiResponse.success(request.active());
    }

    private static String code(String value) { return value.trim().toUpperCase(Locale.ROOT); }
    private static String pattern(String value) { return "%"+value.trim().toLowerCase(Locale.ROOT)+"%"; }

    public record State(String code, String name) {}
    public record District(UUID id,String stateCode,String districtCode,String stateName,String districtName,boolean active) {}
    public record DistrictRequest(@NotBlank @Pattern(regexp="[a-zA-Z0-9_-]{1,3}") String stateCode,
            @NotBlank @Pattern(regexp="[a-zA-Z0-9_-]{1,8}") String districtCode,
            @NotBlank @Size(max=100) String stateName, @NotBlank @Size(max=100) String districtName,
            @NotBlank @Size(min=8,max=500) String reason) {}
    public record ActiveRequest(@NotNull Boolean active,@NotBlank @Size(min=8,max=500) String reason) {}
}
