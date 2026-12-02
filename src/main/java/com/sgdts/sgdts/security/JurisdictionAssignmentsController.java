package com.sgdts.sgdts.security;

import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.beneficiary.JurisdictionNode.Kind;
import com.sgdts.sgdts.common.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import java.time.*;
import java.util.*;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class JurisdictionAssignmentsController {
    private final JdbcTemplate jdbc;
    private final UserAccountRepository accounts;
    private final OperationalAuditService audit;

    @GetMapping("/verification/applications/{id}/locality")
    public ApiResponse<List<Map<String,Object>>> caseLocality(@PathVariable UUID id) {
        return ApiResponse.success(jdbc.queryForList("""
                select n.id as "id", n.name as "name", n.code as "code"
                from grant_application a join jurisdiction_nodes n on n.id=a.jurisdiction_locality_id where a.id=?
                """,id));
    }

    @PutMapping("/verification/applications/{id}/locality")
    @Transactional
    public ApiResponse<UUID> setCaseLocality(@PathVariable UUID id,@Valid @RequestBody CaseLocalityRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockAdministrators();
        var existing = jdbc.query("select jurisdiction_locality_id from grant_application where id=? for update",
                (r,n)->Optional.ofNullable(r.getObject(1,UUID.class)),id);
        if (existing.isEmpty()) throw new NotFoundException("Application",id);
        if (existing.getFirst().filter(request.localityId()::equals).isPresent()) return ApiResponse.success(request.localityId());
        if (jdbc.queryForObject("""
                select count(*) from verification_tasks where application_id=? and assigned_officer_id is not null
                and status not in ('COMPLETED','CANCELLED')
                """,Long.class,id)>0) throw new BusinessException("Resolve open assigned tasks before changing case locality");
        if (jdbc.queryForObject("""
                select count(*) from grant_application a join beneficiaries b on b.id=a.beneficiary_id
                join analytics_jurisdictions d
                  on lower(trim(b.state)) in (lower(trim(d.state_name)),lower(trim(d.state_code)))
                 and lower(trim(b.district)) in (lower(trim(d.district_name)),lower(trim(d.district_code)))
                join jurisdiction_nodes n on n.district_id=d.id
                where a.id=? and n.id=? and d.active=true and n.active=true
                """,Long.class,id,request.localityId())!=1)
            throw new BusinessException("Locality must be active and in the application's registered district");
        jdbc.update("update grant_application set jurisdiction_locality_id=? where id=?",request.localityId(),id);
        audit.record(actor,"CASE_LOCALITY_CHANGED","APPLICATION",id,id,request.reason(),"SUCCESS",
                existing.getFirst().map(UUID::toString).orElse("Unspecified")+" -> "+request.localityId());
        return ApiResponse.success(request.localityId());
    }

    @GetMapping("/jurisdictions/{district}/localities")
    public ApiResponse<List<Map<String,Object>>> localities(@PathVariable UUID district,
            @RequestParam(required=false) UUID parent, @RequestParam(defaultValue="false") boolean includeInactive,
            @RequestParam(defaultValue="0") int page) {
        if (page < 0) throw new BusinessException("Invalid page");
        var sql = """
                select id as "id", kind as "kind", code as "code", name as "name", active as "active"
                from jurisdiction_nodes where district_id=? and (active=true or ?=true) and
                """;
        var suffix = " order by name,id limit 100 offset ?";
        return ApiResponse.success(parent == null
                ? jdbc.queryForList(sql+" parent_id is null"+suffix,district,includeInactive,page*100L)
                : jdbc.queryForList(sql+" parent_id=?"+suffix,district,includeInactive,parent,page*100L));
    }

    @PostMapping("/jurisdictions/{district}/localities")
    @Transactional
    public ApiResponse<UUID> create(@PathVariable UUID district, @Valid @RequestBody LocalityRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockAdministrators();
        requireDistrict(district);
        Kind parent = request.parentId() == null ? null : jdbc.query(
                "select kind from jurisdiction_nodes where id=? and district_id=? and active=true",
                (r,n)->Kind.valueOf(r.getString(1)), request.parentId(),district).stream().findFirst()
                .orElseThrow(()->new BusinessException("Parent must belong to this district and be active"));
        boolean valid = switch (request.kind()) {
            case SUB_DISTRICT -> parent == null;
            case BLOCK -> parent == null || parent == Kind.SUB_DISTRICT;
            case LOCAL_BODY, CITY, VILLAGE -> parent == Kind.BLOCK || parent == Kind.SUB_DISTRICT;
            case WARD -> parent == Kind.LOCAL_BODY || parent == Kind.CITY || parent == Kind.VILLAGE;
        };
        if (!valid) throw new BusinessException("Invalid parent for this locality type");
        String code = request.code().trim().toUpperCase(Locale.ROOT);
        String name = request.name().trim();
        var duplicates = jdbc.queryForObject("""
                select count(*) from jurisdiction_nodes where district_id=?
                and (parent_id=? or (parent_id is null and ?=true))
                and (lower(code)=lower(?) or lower(name)=lower(?))
                """, Long.class,district, request.parentId(),parent == null,code,name);
        if (duplicates > 0) throw new ConflictException("Name or code already exists under this parent");
        var id = UUID.randomUUID();
        jdbc.update("insert into jurisdiction_nodes(id,district_id,parent_id,kind,code,name,active) values(?,?,?,?,?,?,true)",
                id,district,request.parentId(),request.kind().name(),code,name);
        audit.record(actor,"LOCALITY_CREATED","JURISDICTION",id,null,request.reason(),"SUCCESS",request.kind()+" "+code);
        return ApiResponse.success(id);
    }

    @PatchMapping("/jurisdictions/localities/{id}/active")
    @Transactional
    public ApiResponse<Boolean> setActive(@PathVariable UUID id, @Valid @RequestBody ActiveRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockAdministrators();
        var rows = jdbc.query("select district_id,parent_id,active from jurisdiction_nodes where id=?",
                (r,n)->new Node(r.getObject(1,UUID.class), r.getObject(2,UUID.class),r.getBoolean(3)),id);
        if (rows.isEmpty()) throw new NotFoundException("Locality",id);
        var node = rows.getFirst();
        if (node.active()==request.active()) return ApiResponse.success(node.active());
        if (request.active()) {
            requireDistrict(node.district());
            if (node.parent()!=null && jdbc.queryForObject("select count(*) from jurisdiction_nodes where id=? and active=true",Long.class,node.parent())==0)
                throw new BusinessException("Activate the parent first");
        } else if (jdbc.queryForObject("select count(*) from jurisdiction_nodes where parent_id=? and active=true",Long.class,id)>0
                || jdbc.queryForObject("""
                    select count(*) from grant_application a join verification_tasks t on t.application_id=a.id
                    where a.jurisdiction_locality_id=? and t.status not in ('COMPLETED','CANCELLED')
                    """,Long.class,id)>0
                || jdbc.queryForObject("""
                    select count(*) from officer_jurisdictions where locality_id=?
                    and (effective_until is null or effective_until>=?)
                    """,Long.class,id,today())>0) {
            throw new BusinessException("Deactivate child localities and end current or scheduled assignments first");
        }
        jdbc.update("update jurisdiction_nodes set active=? where id=?",request.active(),id);
        audit.record(actor,"LOCALITY_STATUS_CHANGED","JURISDICTION",id,null,request.reason(),"SUCCESS",node.active()+" -> "+request.active());
        return ApiResponse.success(request.active());
    }

    @GetMapping("/accounts/{account}/jurisdictions")
    public ApiResponse<List<Map<String,Object>>> assignments(@PathVariable UUID account,
            @RequestParam(defaultValue="0") int page) {
        if (page<0) throw new BusinessException("Invalid page");
        if (!accounts.existsById(account)) throw new NotFoundException("Account",account);
        return ApiResponse.success(jdbc.queryForList("""
                select a.id as "id", d.state_name as "state",d.district_name as "district", n.name as "locality",
                a.role as "role",a.effective_from as "effectiveFrom",a.effective_until as "effectiveUntil",
                a.reason as "reason",a.assigned_by as "assignedBy",a.created_at as "createdAt",
                a.primary_assignment as "primaryAssignment",
                case when a.superseded_at is not null then 'SUPERSEDED'
                    when a.effective_from>? then 'SCHEDULED' when a.effective_until<? then 'ENDED' else 'CURRENT' end as "status"
                from officer_jurisdictions a join analytics_jurisdictions d on d.id=a.district_id
                left join jurisdiction_nodes n on n.id=a.locality_id
                where a.account_id=? order by a.created_at desc,a.id limit 25 offset ?
                """,today(),today(),account,page*25L));
    }

    @PostMapping("/accounts/{account}/jurisdictions")
    @Transactional
    public ApiResponse<UUID> assign(@PathVariable UUID account, @Valid @RequestBody AssignmentRequest request,
            @AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockAdministrators();
        var user = accounts.lockById(account).orElseThrow(()->new NotFoundException("Account",account));
        if (user.getOfficerId()==null || jdbc.queryForObject("select count(*) from officer_profiles where lower(officer_id)=lower(?) and active=true",
                Long.class,user.getOfficerId())!=1) throw new BusinessException("An active officer profile is required");
        requireDistrict(request.districtId());
        if (request.localityId()!=null && jdbc.queryForObject(
                "select count(*) from jurisdiction_nodes where id=? and district_id=? and active=true",
                Long.class,request.localityId(),request.districtId())!=1)
            throw new BusinessException("Locality must belong to the selected district and be active");
        if (request.effectiveUntil()!=null && request.effectiveUntil().isBefore(request.effectiveFrom()))
            throw new BusinessException("End date must be on or after the start date");
        if (jdbc.queryForObject("""
                select count(*) from officer_jurisdictions where account_id=? and district_id=? and role=?
                and superseded_at is null and (locality_id=? or (locality_id is null and ?=true))
                and effective_from<=? and (effective_until is null or effective_until>=?)
                """,Long.class,account,request.districtId(),user.getRole().name(),request.localityId(),request.localityId()==null,
                request.effectiveUntil()==null?LocalDate.of(9999,12,31):request.effectiveUntil(),request.effectiveFrom())>0)
            throw new ConflictException("This officer already has an overlapping assignment for this jurisdiction");
        var id = UUID.randomUUID();
        jdbc.update("""
                insert into officer_jurisdictions(id,account_id,district_id,locality_id,role,assigned_by,reason,effective_from,effective_until,created_at)
                values(?,?,?,?,?,?,?,?,?,?)
                """,id,account,request.districtId(),request.localityId(),user.getRole().name(),actor.id(),request.reason(),
                request.effectiveFrom(),request.effectiveUntil(),LocalDateTime.now());
        audit.record(actor,"OFFICER_JURISDICTION_ASSIGNED","USER_ACCOUNT",account,null,request.reason(),"SUCCESS",id.toString());
        return ApiResponse.success(id);
    }

    @PatchMapping("/accounts/{account}/jurisdictions/{id}/end")
    @Transactional
    public ApiResponse<Boolean> end(@PathVariable UUID account,@PathVariable UUID id,
            @Valid @RequestBody EndRequest request,@AuthenticationPrincipal AccountPrincipal actor) {
        accounts.lockById(account).orElseThrow(()->new NotFoundException("Account",account));
        var rows=jdbc.query("select effective_from,effective_until from officer_jurisdictions where id=? and account_id=? and primary_assignment=false",
                (r,n)->new Period(r.getObject(1,LocalDate.class),r.getObject(2,LocalDate.class)),id,account);
        if (rows.isEmpty()) throw new NotFoundException("Assignment",id);
        var period=rows.getFirst();
        if (request.date().isBefore(today()) || request.date().isBefore(period.from())
                || period.until()!=null && request.date().isAfter(period.until()))
            throw new BusinessException("Choose a date within the remaining assignment period");
        jdbc.update("update officer_jurisdictions set effective_until=? where id=?",request.date(),id);
        audit.record(actor,"OFFICER_JURISDICTION_ENDED","USER_ACCOUNT",account,null,request.reason(),"SUCCESS",
                id+": "+period.until()+" -> "+request.date());
        return ApiResponse.success(true);
    }

    private void requireDistrict(UUID district) {
        if (jdbc.queryForObject("select count(*) from analytics_jurisdictions where id=? and active=true",Long.class,district)!=1)
            throw new BusinessException("Select an active district");
    }

    public static LocalDate today() { return LocalDate.now(ZoneId.of("Asia/Kolkata")); }
    private record Node(UUID district,UUID parent,boolean active) {}
    private record Period(LocalDate from,LocalDate until) {}
    public record LocalityRequest(UUID parentId,@NotNull Kind kind,@NotBlank @Pattern(regexp="[A-Za-z0-9_-]{1,32}") String code,
            @NotBlank @Size(max=100) String name,@NotBlank @Size(min=8,max=500) String reason) {}
    public record ActiveRequest(@NotNull Boolean active,@NotBlank @Size(min=8,max=500) String reason) {}
    public record AssignmentRequest(@NotNull UUID districtId,UUID localityId,@NotNull LocalDate effectiveFrom,LocalDate effectiveUntil,
            @NotBlank @Size(min=8,max=500) String reason) {}
    public record EndRequest(@NotNull LocalDate date,@NotBlank @Size(min=8,max=500) String reason) {}
    public record CaseLocalityRequest(@NotNull UUID localityId,@NotBlank @Size(min=8,max=500) String reason) {}
}
