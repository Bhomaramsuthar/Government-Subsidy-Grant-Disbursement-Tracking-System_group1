package com.sgdts.sgdts.verification;

import com.sgdts.sgdts.common.*;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.verification.dto.OfficerWorkspaceDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.UUID;

@RestController @RequiredArgsConstructor
public class OfficerWorkspaceController {
    private final OfficerWorkspaceService service;

    @GetMapping("/api/v1/officer/workspace/tasks")
    public ResponseEntity<ApiResponse<PagedResponse<QueueItem>>> queue(@AuthenticationPrincipal AccountPrincipal actor,
       @RequestParam(required=false) String officerId,
       @RequestParam(required=false) String status,@RequestParam(required=false) String applicationRef,
       @RequestParam(required=false) String beneficiaryName,@RequestParam(required=false) String schemeName,
       @RequestParam(required=false) String location,@RequestParam(required=false) LocalDateTime fromDate,
       @RequestParam(required=false) LocalDateTime toDate,@RequestParam(required=false) LocalDateTime dueBefore,
       @RequestParam(required=false) String priority,@RequestParam(defaultValue="0") int page,
       @RequestParam(defaultValue="20") int size,@RequestParam(defaultValue="deadline") String sort){
        if(officerId!=null&&!officerId.isBlank()) throw new org.springframework.security.access.AccessDeniedException("Officer identity is derived from the authenticated session and cannot be supplied as a query parameter");
        return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(service.queue(actor,status,applicationRef,beneficiaryName,schemeName,location,fromDate,toDate,dueBefore,priority,page,size,sort))));
    }

    @GetMapping("/api/v1/officer/workspace/dashboard")
    public ResponseEntity<ApiResponse<DashboardMetrics>> dashboard(@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.ok(ApiResponse.success(service.dashboard(actor)));}

    @GetMapping("/api/v1/officer/workspace/tasks/{taskId}")
    public ResponseEntity<ApiResponse<WorkspaceDetail>> detail(@PathVariable UUID taskId,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.ok(ApiResponse.success(service.detail(taskId,actor)));}

    @PostMapping("/api/v1/officer/workspace/tasks/{taskId}/visits")
    public ResponseEntity<ApiResponse<VisitView>> visit(@PathVariable UUID taskId,@AuthenticationPrincipal AccountPrincipal actor,@Valid @RequestBody VisitRequest request){return ResponseEntity.ok(ApiResponse.success("Field visit saved",service.recordVisit(taskId,actor,request)));}

    @PostMapping(value="/api/v1/officer/workspace/tasks/{taskId}/evidence",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<EvidenceView>> uploadEvidence(@PathVariable UUID taskId,@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(required=false) String evidenceType,@RequestParam(required=false) String notes,@RequestParam MultipartFile file){return ResponseEntity.ok(ApiResponse.success("Field evidence stored",service.uploadEvidence(taskId,actor,evidenceType,notes,file)));}

    @GetMapping("/api/v1/officer/workspace/tasks/{taskId}/evidence/{evidenceId}/content")
    public ResponseEntity<byte[]> evidenceContent(@PathVariable UUID taskId,@PathVariable UUID evidenceId,@AuthenticationPrincipal AccountPrincipal actor){VerificationEvidence item=service.getEvidence(taskId,evidenceId,actor);return ResponseEntity.ok().contentType(MediaType.parseMediaType(item.getContentType())).header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.inline().filename(item.getFileName(),StandardCharsets.UTF_8).build().toString()).body(item.getContent());}

    @PutMapping("/api/v1/admin/verification/tasks/{taskId}/checklist/{itemKey}")
    public ResponseEntity<ApiResponse<ChecklistItemView>> configure(@PathVariable UUID taskId,@PathVariable String itemKey,@AuthenticationPrincipal AccountPrincipal actor,@Valid @RequestBody ChecklistUpdateRequest request){return ResponseEntity.ok(ApiResponse.success("Checklist requirement saved",service.configureChecklist(taskId,itemKey,actor,request)));}

    @PutMapping("/api/v1/officer/workspace/tasks/{taskId}/checklist/{itemKey}")
    public ResponseEntity<ApiResponse<ChecklistItemView>> checklist(@PathVariable UUID taskId,@PathVariable String itemKey,@AuthenticationPrincipal AccountPrincipal actor,@Valid @RequestBody ChecklistUpdateRequest request){return ResponseEntity.ok(ApiResponse.success("Checklist result saved",service.updateChecklistResult(taskId,itemKey,actor,request)));}

    @PostMapping("/api/v1/officer/workspace/tasks/{taskId}/reports")
    public ResponseEntity<ApiResponse<ReportView>> report(@PathVariable UUID taskId,@AuthenticationPrincipal AccountPrincipal actor,@Valid @RequestBody ReportRequest request){return ResponseEntity.ok(ApiResponse.success("Verification report submitted",service.submitReport(taskId,actor,request)));}

    @PostMapping("/api/v1/officer/workspace/tasks/{taskId}/district-decisions")
    public ResponseEntity<ApiResponse<ReviewView>> districtDecision(@PathVariable UUID taskId,@AuthenticationPrincipal AccountPrincipal actor,@Valid @RequestBody DistrictDecisionRequest request){return ResponseEntity.ok(ApiResponse.success("District recommendation recorded",service.districtDecision(taskId,actor,request)));}

    @GetMapping("/api/v1/officer/workspace/tasks/{taskId}/history")
    public ResponseEntity<ApiResponse<java.util.List<AuditView>>> history(@PathVariable UUID taskId,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.ok(ApiResponse.success(service.history(taskId,actor)));}

    @GetMapping("/api/v1/officer/notifications")
    public ResponseEntity<ApiResponse<PagedResponse<NotificationView>>> inbox(@AuthenticationPrincipal AccountPrincipal actor,@RequestParam(defaultValue="0") int page,@RequestParam(defaultValue="30") int size){if(page<0||size<1||size>100)throw new BusinessException("Invalid page size");return ResponseEntity.ok(ApiResponse.success(PagedResponse.from(service.inbox(actor,PageRequest.of(page,size)))));}

    @PatchMapping("/api/v1/officer/notifications/{id}/read")
    public ResponseEntity<ApiResponse<NotificationView>> markRead(@PathVariable UUID id,@AuthenticationPrincipal AccountPrincipal actor){return ResponseEntity.ok(ApiResponse.success(service.markNotificationRead(id,actor)));}
}
