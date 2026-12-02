package com.sgdts.sgdts.beneficiary;

import com.sgdts.sgdts.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController
@RequestMapping("/api/v1/jurisdictions")
@RequiredArgsConstructor
public class JurisdictionDirectoryController {
    private final JurisdictionDirectory directory;

    @GetMapping
    public ApiResponse<List<JurisdictionDirectory.District>> list() {
        return ApiResponse.success(directory.districts());
    }
}
