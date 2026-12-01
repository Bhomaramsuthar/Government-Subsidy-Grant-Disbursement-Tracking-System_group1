package com.sgdts.sgdts.notification;
import com.sgdts.sgdts.common.ApiResponse;import lombok.RequiredArgsConstructor;import org.springframework.http.ResponseEntity;import org.springframework.web.bind.annotation.*;import java.util.List;import java.util.UUID;
@RestController @RequestMapping("/api/v1/notifications") @RequiredArgsConstructor
public class BeneficiaryNotificationController {
 private final BeneficiaryNotificationService service;
 @GetMapping public ResponseEntity<ApiResponse<List<BeneficiaryNotification>>> list(@RequestParam(required=false) UUID applicationId){return ResponseEntity.ok(ApiResponse.success(service.list(applicationId)));}
 @GetMapping("/{id}") public ResponseEntity<ApiResponse<BeneficiaryNotification>> get(@PathVariable UUID id){return ResponseEntity.ok(ApiResponse.success(service.get(id)));}
}
