package com.sgdts.sgdts.documents;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.common.BusinessException;
import com.sgdts.sgdts.common.ConflictException;
import com.sgdts.sgdts.common.NotFoundException;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.SgdtsRole;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.UUID;

@Service @RequiredArgsConstructor @Transactional
public class ApplicationDocumentService {
    private final ApplicationDocumentRepository documentRepository;
    private final ApplicationRepository applicationRepository;
    private final DocumentFileValidator validator;
    private final DocumentReviewRecordRepository reviewHistory;
    private final OperationalAuditService audit;
    private final DocumentContentStorage storage;

    public ApplicationDocumentResponse upload(UUID applicationId,String documentType,String notes,MultipartFile file,AccountPrincipal actor,UUID replaceDocumentId){
        GrantApplication application=applicationRepository.findById(applicationId).orElseThrow(()->new NotFoundException("Application",applicationId));
        if (documentType != null && documentType.trim().length() > 120) {
            throw new BusinessException("Document category must be 120 characters or fewer");
        }
        if (notes != null && notes.length() > 4000) {
            throw new BusinessException("Document notes must be 4000 characters or fewer");
        }
        byte[] bytes;try{bytes=file==null?null:file.getBytes();}catch(IOException ex){throw new BusinessException("Could not read the uploaded document");}
        var validated=validator.validate(file==null?null:file.getOriginalFilename(),file==null?null:file.getContentType(),bytes);
        UUID groupId;int version;ApplicationDocument previous=null;
        if(replaceDocumentId!=null){
            previous=documentRepository.findByIdAndApplicationId(replaceDocumentId,applicationId).orElseThrow(()->new NotFoundException("ApplicationDocument",replaceDocumentId));
            if(!previous.isCurrentVersion())throw new ConflictException("Only the current document version can be replaced");
            if (actor != null && actor.role() == SgdtsRole.BENEFICIARY
                    && (!actor.beneficiaryId().toString().equals(previous.getUploadedBy()) || previous.getReviewStatus() == DocumentReviewStatus.VERIFIED)) {
                throw new org.springframework.security.access.AccessDeniedException("Only your own unverified documents can be replaced");
            }
            groupId=previous.getDocumentGroupId();version=previous.getVersionNumber()+1;
            previous.setCurrentVersion(false);previous.setReviewStatus(DocumentReviewStatus.SUPERSEDED);documentRepository.save(previous);
        }else{groupId=UUID.randomUUID();version=1;}
        String uploader=actor==null?"SYSTEM":actor.officerId()!=null?actor.officerId():actor.beneficiaryId()!=null?actor.beneficiaryId().toString():actor.id().toString();
        DocumentContentStorage.StoredObject stored;try{stored=storage.store(groupId,version,validated.contentType(),bytes);}catch(RuntimeException ex){throw new StorageUnavailableException("Secure document storage is unavailable; the document was not accepted");}
        boolean cleanupOnCompletion = stored.storageKey() != null
                && TransactionSynchronizationManager.isSynchronizationActive();
        if (cleanupOnCompletion) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCompletion(int status) {
                    if (status == STATUS_ROLLED_BACK) storage.delete(stored.storageKey());
                }
            });
        }
        ApplicationDocument saved;
        try{
            saved=documentRepository.save(ApplicationDocument.builder().applicationId(applicationId).beneficiaryId(application.getBeneficiaryId()).documentGroupId(groupId).versionNumber(version).currentVersion(true).documentType(documentType==null||documentType.isBlank()?"Supporting document":documentType.trim()).fileName(validated.fileName()).contentType(validated.contentType()).fileSize(bytes.length).sha256(sha256(bytes)).uploadedBy(uploader).reviewStatus(DocumentReviewStatus.UPLOADED).storageKey(stored.storageKey()).content(stored.databaseContent()).notes(notes).build());
            audit.record(actor,replaceDocumentId==null?"DOCUMENT_UPLOADED":"DOCUMENT_VERSION_REPLACED","APPLICATION_DOCUMENT",saved.getId(),applicationId,notes,"SUCCESS","version="+version+"; category="+saved.getDocumentType()+"; sha256="+saved.getSha256());
        }
        catch(RuntimeException ex){if (!cleanupOnCompletion && stored.storageKey() != null) storage.delete(stored.storageKey());throw ex;}
        return documentResponse(ApplicationDocumentResponse.from(saved), saved.getUploadedBy(), actor);
    }

    @Transactional(readOnly=true) public List<ApplicationDocumentResponse> list(UUID applicationId) {
        return list(applicationId, null);
    }

    @Transactional(readOnly=true) public List<ApplicationDocumentResponse> list(UUID applicationId, AccountPrincipal actor){
        if(!applicationRepository.existsById(applicationId))throw new NotFoundException("Application",applicationId);
        return documentRepository.findByApplicationIdOrderByUploadedAtDesc(applicationId).stream().map(d -> documentResponse(ApplicationDocumentResponse.from(d), d.getUploadedBy(), actor)).toList();
    }

    private ApplicationDocumentResponse documentResponse(ApplicationDocumentResponse response, String uploader, AccountPrincipal actor) {
        return actor != null && actor.role() == SgdtsRole.BENEFICIARY
                ? response.forBeneficiary(actor.beneficiaryId().toString().equals(uploader)) : response;
    }

    @Transactional(readOnly=true) public List<ApplicationDocumentResponse> versions(UUID applicationId,UUID groupId){
        return documentRepository.findByApplicationIdAndDocumentGroupIdOrderByVersionNumberDesc(applicationId,groupId).stream().map(ApplicationDocumentResponse::from).toList();
    }
    public DocumentMetadata get(UUID applicationId,UUID documentId,AccountPrincipal actor){
        DocumentMetadata doc=metadata(applicationId, documentId);
        audit.record(actor,"DOCUMENT_ACCESSED","APPLICATION_DOCUMENT",doc.getId(),applicationId,null,"SUCCESS","version="+doc.getVersionNumber());return doc;
    }
    public byte[] content(UUID applicationId,UUID documentId,AccountPrincipal actor){ApplicationDocument doc=documentRepository.findByIdAndApplicationId(documentId,applicationId).orElseThrow(()->new NotFoundException("ApplicationDocument",documentId));byte[] bytes;try{bytes=storage.load(doc);}catch(RuntimeException ex){audit.record(actor,"DOCUMENT_ACCESSED","APPLICATION_DOCUMENT",doc.getId(),applicationId,null,"FAILURE","version="+doc.getVersionNumber()+"; storage unavailable");throw new StorageUnavailableException("Document storage is temporarily unavailable");}audit.record(actor,"DOCUMENT_ACCESSED","APPLICATION_DOCUMENT",doc.getId(),applicationId,null,"SUCCESS","version="+doc.getVersionNumber());return bytes;}
    @Transactional(readOnly=true) public DocumentMetadata metadata(UUID applicationId,UUID documentId){return documentRepository.findProjectedByIdAndApplicationId(documentId,applicationId).orElseThrow(()->new NotFoundException("ApplicationDocument",documentId));}
    public List<DocumentReviewRecord> reviewHistory(UUID applicationId,UUID documentId){
        ApplicationDocument doc=documentRepository.findByIdAndApplicationId(documentId,applicationId).orElseThrow(()->new NotFoundException("ApplicationDocument",documentId));
        return reviewHistory.findByDocumentIdOrderByRecordedAtDesc(doc.getDocumentGroupId());
    }
    public ApplicationDocumentResponse review(UUID applicationId,UUID documentId,DocumentReviewStatus status,String reason,AccountPrincipal actor){
        ApplicationDocument doc=documentRepository.findByIdAndApplicationId(documentId,applicationId).orElseThrow(()->new NotFoundException("ApplicationDocument",documentId));
        if(!doc.isCurrentVersion())throw new ConflictException("Superseded document versions cannot be reviewed");
        if(status==null||status==DocumentReviewStatus.UPLOADED||status==DocumentReviewStatus.SUPERSEDED)throw new BusinessException("Choose a valid review status");
        if(reason==null||reason.isBlank())throw new BusinessException("A review reason is required");
        boolean allowed=switch(doc.getReviewStatus()){
            case UPLOADED -> status==DocumentReviewStatus.UNDER_REVIEW;
            case UNDER_REVIEW -> status==DocumentReviewStatus.VERIFIED||status==DocumentReviewStatus.REJECTED||status==DocumentReviewStatus.ADDITIONAL_INFORMATION_REQUIRED;
            case REJECTED,ADDITIONAL_INFORMATION_REQUIRED -> status==DocumentReviewStatus.UNDER_REVIEW;
            case VERIFIED,SUPERSEDED -> false;
        };
        if(!allowed)throw new ConflictException("Document review must follow the upload, review, decision, and clarification sequence");
        doc.setReviewStatus(status);doc.setReviewedBy(actor.officerId());doc.setReviewedAt(java.time.LocalDateTime.now());doc.setRejectionReason(status==DocumentReviewStatus.REJECTED||status==DocumentReviewStatus.ADDITIONAL_INFORMATION_REQUIRED?reason.trim():null);doc=documentRepository.save(doc);
        reviewHistory.save(DocumentReviewRecord.builder().documentId(doc.getDocumentGroupId()).applicationId(applicationId).documentVersion(doc.getVersionNumber()).actorId(actor.officerId()).actorRole(actor.role().name()).status(status).reason(reason.trim()).build());
        audit.record(actor,"DOCUMENT_"+status.name(),"APPLICATION_DOCUMENT",doc.getId(),applicationId,reason,"SUCCESS","version="+doc.getVersionNumber());return ApplicationDocumentResponse.from(doc);
    }
    private String sha256(byte[] data){try{return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));}catch(NoSuchAlgorithmException e){throw new IllegalStateException("SHA-256 is unavailable",e);}}
}
