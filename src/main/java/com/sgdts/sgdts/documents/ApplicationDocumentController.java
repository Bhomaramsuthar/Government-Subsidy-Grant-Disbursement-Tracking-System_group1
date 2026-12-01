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

@RestController
@RequestMapping("/api/v1/applications/{applicationId}/documents")
@RequiredArgsConstructor
public class ApplicationDocumentController {
    private final ApplicationDocumentService service;

    @GetMapping
    public ResponseEntity<ApiResponse<List<ApplicationDocumentResponse>>> list(@PathVariable UUID applicationId) {
        return ResponseEntity.ok(ApiResponse.success(service.list(applicationId)));
    }

    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<ApplicationDocumentResponse>> upload(@PathVariable UUID applicationId,
            @RequestParam UUID beneficiaryId, @RequestParam String documentType,
            @RequestParam(required = false) String notes, @RequestParam MultipartFile file) {
        return ResponseEntity.ok(ApiResponse.success("Document stored for verification",
                service.upload(applicationId, beneficiaryId, documentType, notes, file)));
    }

    @GetMapping("/{documentId}/content")
    public ResponseEntity<byte[]> content(@PathVariable UUID applicationId, @PathVariable UUID documentId) {
        ApplicationDocument document = service.get(applicationId, documentId);
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(document.getContentType()))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.inline()
                        .filename(document.getFileName(), StandardCharsets.UTF_8).build().toString())
                .body(document.getContent());
    }
}
