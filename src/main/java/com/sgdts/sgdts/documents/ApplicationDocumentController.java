package com.sgdts.sgdts.documents;

import com.sgdts.sgdts.common.ApiResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;
import com.sgdts.sgdts.security.AccountPrincipal;
import org.springframework.security.core.annotation.AuthenticationPrincipal;

@RestController
@RequestMapping("/api/v1/applications/{applicationId}/documents")
@RequiredArgsConstructor
public class ApplicationDocumentController {
    private final ApplicationDocumentService service;
    private final DocumentAccessService access;

    @GetMapping
    public ResponseEntity<ApiResponse<List<ApplicationDocumentResponse>>> list(@PathVariable UUID applicationId,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireRead(applicationId,null,principal);
        return ResponseEntity.ok(ApiResponse.success(service.list(applicationId,principal).stream().filter(d->access.categoryVisible(d.documentType(),principal)).toList()));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ApplicationDocumentResponse>> upload(@PathVariable UUID applicationId,
            @RequestParam(required=false) UUID beneficiaryId, @RequestParam String documentType,
            @RequestParam(required = false) String notes, @RequestParam MultipartFile file,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireUpload(applicationId,documentType,principal);
        if(beneficiaryId!=null&&(principal.beneficiaryId()==null||!beneficiaryId.equals(principal.beneficiaryId()))) throw new org.springframework.security.access.AccessDeniedException("Beneficiary identity is derived from the signed-in account");
        return ResponseEntity.ok(ApiResponse.success("Document stored for verification",
                service.upload(applicationId, documentType, notes, file,principal,null)));
    }

    @PostMapping(value="/{documentId}/versions",consumes=MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ApplicationDocumentResponse>> replace(@PathVariable UUID applicationId,@PathVariable UUID documentId,@RequestParam String documentType,@RequestParam(required=false) String notes,@RequestParam MultipartFile file,@AuthenticationPrincipal AccountPrincipal principal){access.requireUpload(applicationId,documentType,principal);
        var original = service.metadata(applicationId, documentId);
        access.requireUpload(applicationId, original.getDocumentType(), principal);
        if (!original.getDocumentType().equalsIgnoreCase(documentType.trim())) {
            throw new com.sgdts.sgdts.common.BusinessException("A replacement must retain the original document category");
        }
        return ResponseEntity.ok(ApiResponse.success("New document version stored",service.upload(applicationId,original.getDocumentType(),notes,file,principal,documentId)));
    }

    @GetMapping("/{documentId}/versions")
    public ResponseEntity<ApiResponse<List<ApplicationDocumentResponse>>> versions(@PathVariable UUID applicationId,@PathVariable UUID documentId,@AuthenticationPrincipal AccountPrincipal principal){access.requireRead(applicationId,null,principal);var doc=service.metadata(applicationId,documentId);access.requireRead(applicationId,doc.getDocumentType(),principal);service.get(applicationId,documentId,principal);return ResponseEntity.ok(ApiResponse.success(service.versions(applicationId,doc.getDocumentGroupId()).stream().filter(version -> access.categoryVisible(version.documentType(),principal)).map(version -> principal.role()==com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY ? version.forBeneficiary(false) : version).toList()));}

    @PostMapping("/{documentId}/review")
    public ResponseEntity<ApiResponse<ApplicationDocumentResponse>> review(@PathVariable UUID applicationId,@PathVariable UUID documentId,@RequestBody DocumentReviewRequest request,@AuthenticationPrincipal AccountPrincipal principal){access.requireRead(applicationId,null,principal);var meta=service.metadata(applicationId,documentId);access.requireReview(applicationId,meta.getDocumentType(),principal);return ResponseEntity.ok(ApiResponse.success("Document review recorded",service.review(applicationId,documentId,request.status(),request.reason(),principal)));}

    @GetMapping("/{documentId}/review-history")
    public ResponseEntity<ApiResponse<List<DocumentReviewRecord>>> reviewHistory(@PathVariable UUID applicationId,@PathVariable UUID documentId,@AuthenticationPrincipal AccountPrincipal principal){access.requireRead(applicationId,null,principal);var meta=service.metadata(applicationId,documentId);access.requireRead(applicationId,meta.getDocumentType(),principal);if (principal.role() == com.sgdts.sgdts.security.SgdtsRole.BENEFICIARY) throw new org.springframework.security.access.AccessDeniedException("Officer review history is restricted");service.get(applicationId,documentId,principal);return ResponseEntity.ok(ApiResponse.success(service.reviewHistory(applicationId,documentId)));}

    @GetMapping("/{documentId}/content")
    public ResponseEntity<byte[]> content(@PathVariable UUID applicationId, @PathVariable UUID documentId,
            @AuthenticationPrincipal AccountPrincipal principal) {
        access.requireRead(applicationId,null,principal);
        DocumentMetadata metadata=service.metadata(applicationId,documentId);access.requireRead(applicationId,metadata.getDocumentType(),principal);
        DocumentMetadata document = metadata;
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL,"private, no-store")
                .header("X-Content-Type-Options","nosniff")
                .contentType(MediaType.parseMediaType(document.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                        .filename(document.getFileName(), StandardCharsets.UTF_8).build().toString())
                .body(service.content(applicationId,documentId,principal));
    }
    public record DocumentReviewRequest(DocumentReviewStatus status,String reason){}
}
