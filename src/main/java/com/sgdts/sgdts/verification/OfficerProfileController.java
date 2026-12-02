package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.security.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.UUID;

@RestController @RequestMapping("/api/v1/admin/officer-profiles") @RequiredArgsConstructor
public class OfficerProfileController {
    private final OfficerProfileRepository profiles;
    private final UserAccountRepository accounts;

    @GetMapping public ResponseEntity<ApiResponse<List<ProfileView>>> list(){return ResponseEntity.ok(ApiResponse.success(profiles.findAll().stream().map(ProfileView::from).toList()));}

    @PostMapping public ResponseEntity<ApiResponse<ProfileView>> create(@Valid @RequestBody CreateProfileRequest request){
        String officerId=request.officerId().trim();
        if(profiles.findByOfficerIdIgnoreCase(officerId).isPresent()) throw new ConflictException("An officer profile already exists for this officer ID");
        UserAccount account=accounts.findByOfficerIdIgnoreCase(officerId).orElseThrow(()->new BusinessException("Create the officer's login account before creating a jurisdiction profile"));
        if(!account.isActive()||account.getRole()!=roleFor(request.officerType())) throw new BusinessException("Officer account role does not match the selected officer function");
        OfficerProfile saved=profiles.save(OfficerProfile.builder().officerId(officerId).displayName(request.displayName().trim()).officerType(request.officerType()).stateCode(code(request.stateCode(),3,"State code")).districtCode(code(request.districtCode(),8,"District code")).blockCode(request.blockCode()==null||request.blockCode().isBlank()?null:code(request.blockCode(),12,"Block code")).active(true).build());
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResponse.success("Officer profile created",ProfileView.from(saved)));
    }

    @PatchMapping("/{id}/active") public ResponseEntity<ApiResponse<ProfileView>> setActive(@PathVariable UUID id,@RequestBody ActiveRequest request){
        OfficerProfile p=profiles.findById(id).orElseThrow(()->new NotFoundException("Officer profile",id));
        if(request.active()==null) throw new BusinessException("Active state is required");
        p.setActive(request.active());return ResponseEntity.ok(ApiResponse.success("Officer profile updated",ProfileView.from(profiles.save(p))));
    }
    private SgdtsRole roleFor(OfficerType t){return switch(t){case FIELD_COORDINATOR->SgdtsRole.FIELD_OFFICER;case FIELD_VERIFICATION->SgdtsRole.FIELD_VERIFICATION_OFFICER;case BLOCK_PROGRAMME->SgdtsRole.FIELD_OFFICER;case DISTRICT_NODAL->SgdtsRole.DISTRICT_OFFICER;case STATE_REVIEW->SgdtsRole.SANCTIONING_OFFICER;case FINANCE_SANCTION->SgdtsRole.FINANCE_OFFICER;case GENERAL_VERIFICATION->throw new BusinessException("General verification profiles are not permitted for operational assignment");};}
    private String code(String raw,int max,String label){String v=raw==null?"":raw.trim().toUpperCase();if(!v.matches("[A-Z0-9_-]{1,}" )||v.length()>max)throw new BusinessException(label+" must be 1–"+max+" uppercase letters, digits, underscore or hyphen");return v;}
    public record CreateProfileRequest(@NotBlank String officerId,@NotBlank String displayName,@NotNull OfficerType officerType,@NotBlank String stateCode,@NotBlank String districtCode,String blockCode){}
    public record ActiveRequest(Boolean active){}
    public record ProfileView(UUID id,String officerId,String displayName,OfficerType officerType,String stateCode,String districtCode,String blockCode,boolean active){static ProfileView from(OfficerProfile p){return new ProfileView(p.getId(),p.getOfficerId(),p.getDisplayName(),p.getOfficerType(),p.getStateCode(),p.getDistrictCode(),p.getBlockCode(),p.isActive());}}
}
