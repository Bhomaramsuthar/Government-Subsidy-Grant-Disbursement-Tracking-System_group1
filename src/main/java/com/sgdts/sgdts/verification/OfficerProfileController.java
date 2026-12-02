package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.web.bind.annotation.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/admin/officer-profiles")
@RequiredArgsConstructor
public class OfficerProfileController {
    private final OfficerProfileRepository profiles;

    @GetMapping
    public ApiResponse<List<ProfileView>> list(@RequestParam String state,
            @RequestParam(required=false) String district, @RequestParam(defaultValue="") String search) {
        return ApiResponse.success(profiles.availableProfiles(state, district, search,
                LocalDate.now(ZoneId.of("Asia/Kolkata")), PageRequest.of(0,100))
                .stream().map(ProfileView::from).toList());
    }

    public record ProfileView(UUID id, String officerId, String displayName, OfficerType officerType,
            String stateCode, String districtCode, String blockCode, boolean active) {
        static ProfileView from(OfficerProfile p) {
            return new ProfileView(p.getId(),p.getOfficerId(),p.getDisplayName(),p.getOfficerType(),
                    p.getStateCode(),p.getDistrictCode(),p.getBlockCode(),p.isActive());
        }
    }
}
