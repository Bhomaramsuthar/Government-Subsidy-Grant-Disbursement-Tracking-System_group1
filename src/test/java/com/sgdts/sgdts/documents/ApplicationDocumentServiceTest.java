package com.sgdts.sgdts.documents;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.application.GrantApplication;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.security.AccountPrincipal;
import com.sgdts.sgdts.security.SgdtsRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ApplicationDocumentServiceTest {
    @Mock private ApplicationDocumentRepository documentRepository;
    @Mock private ApplicationRepository applicationRepository;
    @Mock private DocumentReviewRecordRepository reviewHistory;
    @Mock private OperationalAuditService audit;
    @Mock private DocumentContentStorage storage;
    private ApplicationDocumentService service;
    private UUID applicationId;
    private UUID beneficiaryId;
    private AccountPrincipal actor;

    @BeforeEach void setUp() {
        service = new ApplicationDocumentService(documentRepository, applicationRepository,
                new DocumentFileValidator(), reviewHistory, audit, storage);
        applicationId = UUID.randomUUID(); beneficiaryId = UUID.randomUUID();
        actor = new AccountPrincipal(UUID.randomUUID(), "beneficiary@example.test", SgdtsRole.BENEFICIARY, null, beneficiaryId);
        lenient().when(applicationRepository.findById(applicationId)).thenReturn(Optional.of(
                GrantApplication.builder().id(applicationId).beneficiaryId(beneficiaryId).build()));
        lenient().when(documentRepository.save(any(ApplicationDocument.class))).thenAnswer(i -> {
            ApplicationDocument d=i.getArgument(0); if(d.getId()==null)d.setId(UUID.randomUUID()); return d;
        });
        lenient().when(storage.store(any(),anyInt(),anyString(),any())).thenAnswer(i -> new DocumentContentStorage.StoredObject(null,(byte[])i.getArgument(3)));
    }

    @Test void storesPdfChecksumAndIdentityFromSession() throws Exception {
        byte[] bytes="%PDF-1.7\nevidence".getBytes(StandardCharsets.UTF_8);
        var saved=service.upload(applicationId,"Identity proof","front page",file("identity.pdf","application/pdf",bytes),actor,null);
        String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        assertThat(saved.sha256()).isNull();
        assertThat(saved.versionNumber()).isEqualTo(1);
        verify(documentRepository).save(argThat(d->d.getUploadedBy().equals(beneficiaryId.toString())&&d.isCurrentVersion()&&checksum.equals(d.getSha256())));
        verify(audit).record(eq(actor),eq("DOCUMENT_UPLOADED"),eq("APPLICATION_DOCUMENT"),any(),eq(applicationId),any(),eq("SUCCESS"),contains("version=1"));
    }

    @Test void rejectsMismatchedMimeAndContentSignature() {
        assertThatThrownBy(()->service.upload(applicationId,"Evidence",null,file("image.png","image/png","%PDF-1.7".getBytes()),actor,null))
                .isInstanceOf(com.sgdts.sgdts.common.BusinessException.class).hasMessageContaining("content");
        assertThatThrownBy(()->service.upload(applicationId,"Evidence",null,file("proof.pdf","image/png","%PDF-1.7".getBytes()),actor,null))
                .isInstanceOf(com.sgdts.sgdts.common.BusinessException.class).hasMessageContaining("MIME");
        verify(documentRepository,never()).save(any());
    }

    @Test void rejectsUnsafeNamesAndEmptyFiles() {
        assertThatThrownBy(()->service.upload(applicationId,"Evidence",null,file("../proof.pdf","application/pdf","%PDF-1.7".getBytes()),actor,null))
                .isInstanceOf(com.sgdts.sgdts.common.BusinessException.class);
        assertThatThrownBy(()->service.upload(applicationId,"Evidence",null,file("empty.pdf","application/pdf",new byte[0]),actor,null))
                .isInstanceOf(com.sgdts.sgdts.common.BusinessException.class).hasMessageContaining("empty");
    }

    @Test void replacementPreservesPriorVersionAndCreatesNextVersion() {
        UUID group=UUID.randomUUID(), oldId=UUID.randomUUID();
        var previous=ApplicationDocument.builder().id(oldId).applicationId(applicationId).beneficiaryId(beneficiaryId)
                .documentGroupId(group).versionNumber(1).currentVersion(true).documentType("Land record")
                .fileName("land.pdf").contentType("application/pdf").fileSize(15).sha256("a".repeat(64)).uploadedBy(beneficiaryId.toString()).build();
        when(documentRepository.findByIdAndApplicationId(oldId,applicationId)).thenReturn(Optional.of(previous));
        var saved=service.upload(applicationId,"Land record","updated scan",file("land-new.pdf","application/pdf","%PDF-2.0\nnew".getBytes()),actor,oldId);
        assertThat(previous.isCurrentVersion()).isFalse();
        assertThat(previous.getReviewStatus()).isEqualTo(DocumentReviewStatus.SUPERSEDED);
        assertThat(saved.documentGroupId()).isEqualTo(group);
        assertThat(saved.versionNumber()).isEqualTo(2);
        assertThat(saved.currentVersion()).isTrue();
    }

    @Test void documentReviewMustFollowConfiguredTransitionsAndRecordHistory(){
        UUID id=UUID.randomUUID();var doc=ApplicationDocument.builder().id(id).applicationId(applicationId).beneficiaryId(beneficiaryId)
                .documentGroupId(UUID.randomUUID()).versionNumber(1).currentVersion(true).documentType("Identity proof")
                .fileName("id.pdf").contentType("application/pdf").fileSize(12).sha256("a".repeat(64)).uploadedBy(beneficiaryId.toString())
                .reviewStatus(DocumentReviewStatus.UPLOADED).build();
        var reviewer=new AccountPrincipal(UUID.randomUUID(),"officer@example.test",SgdtsRole.DISTRICT_OFFICER,"DISTRICT-7",null);
        when(documentRepository.findByIdAndApplicationId(id,applicationId)).thenReturn(Optional.of(doc));
        when(documentRepository.save(any())).thenAnswer(i->i.getArgument(0));
        assertThatThrownBy(()->service.review(applicationId,id,DocumentReviewStatus.VERIFIED,"Checked",reviewer))
                .isInstanceOf(com.sgdts.sgdts.common.ConflictException.class);
        service.review(applicationId,id,DocumentReviewStatus.UNDER_REVIEW,"Received for review",reviewer);
        service.review(applicationId,id,DocumentReviewStatus.VERIFIED,"Matches submitted identity",reviewer);
        assertThat(doc.getReviewStatus()).isEqualTo(DocumentReviewStatus.VERIFIED);
        assertThat(doc.getReviewedBy()).isEqualTo(reviewer.officerId());
        verify(reviewHistory,times(2)).save(any(DocumentReviewRecord.class));
    }

    @Test void enforcesTenMegabyteBoundary() {
        byte[] exact=new byte[10*1024*1024]; System.arraycopy("%PDF-1.7".getBytes(StandardCharsets.UTF_8),0,exact,0,8);
        assertThat(service.upload(applicationId,"Evidence",null,file("limit.pdf","application/pdf",exact),actor,null).fileSize()).isEqualTo(exact.length);
        byte[] over=new byte[exact.length+1];System.arraycopy("%PDF-1.7".getBytes(StandardCharsets.UTF_8),0,over,0,8);
        assertThatThrownBy(()->service.upload(applicationId,"Evidence",null,file("large.pdf","application/pdf",over),actor,null))
                .isInstanceOf(com.sgdts.sgdts.common.BusinessException.class).hasMessageContaining("10 MB");
    }

    private MockMultipartFile file(String name,String type,byte[] content){return new MockMultipartFile("file",name,type,content);}
}
