package com.sgdts.sgdts.notification;
import com.sgdts.sgdts.application.*;import com.sgdts.sgdts.beneficiary.*;import com.sgdts.sgdts.common.NotFoundException;
import lombok.RequiredArgsConstructor;import org.springframework.stereotype.Service;import org.springframework.transaction.annotation.Transactional;import java.util.List;import java.util.UUID;
@Service @RequiredArgsConstructor @Transactional
public class BeneficiaryNotificationService {
 private final BeneficiaryNotificationRepository repository;private final ApplicationService applications;private final BeneficiaryService beneficiaries;
 public void queueDecisionNotice(UUID applicationId, ApplicationStatus decision){
  GrantApplication app=applications.findApplication(applicationId);Beneficiary beneficiary=beneficiaries.getBeneficiary(app.getBeneficiaryId());
  String code;String body;
  switch(decision){
   case APPROVED->{code="APPLICATION_APPROVED";body="Your SGDTS application "+app.getReferenceNumber()+" has been approved. Please sign in to view the sanction and next steps.";}
   case REJECTED->{code="APPLICATION_REJECTED";body="A decision has been recorded for SGDTS application "+app.getReferenceNumber()+". Please sign in to view the decision and applicable review options.";}
   case RETURNED_FOR_CORRECTION->{code="DOCUMENTS_REQUIRED";body="Further information is required for SGDTS application "+app.getReferenceNumber()+". Please sign in to review the requested items.";}
   default->{return;}
  }
  repository.save(BeneficiaryNotification.builder().applicationId(app.getId()).beneficiaryId(beneficiary.getId()).recipientPhone(beneficiary.getPhone()).templateCode(code).messageBody(body).status(NotificationStatus.QUEUED).build());
 }
 public void queueComplianceNotice(UUID applicationId, UUID beneficiaryId, String status) {
     var beneficiary = beneficiaries.getBeneficiary(beneficiaryId);
     repository.save(BeneficiaryNotification.builder().applicationId(applicationId).beneficiaryId(beneficiaryId)
             .recipientPhone(beneficiary.getPhone()).templateCode("COMPLIANCE_" + status)
             .messageBody("Your compliance review is complete. Sign in to view the decision and officer remarks.")
             .status(NotificationStatus.QUEUED).build());
 }

 public void queuePortalNotice(UUID applicationId, String template, String message) {
     var app = applications.findApplication(applicationId);
     var beneficiary = beneficiaries.getBeneficiary(app.getBeneficiaryId());
     repository.save(BeneficiaryNotification.builder().applicationId(applicationId).beneficiaryId(beneficiary.getId())
             .recipientPhone(beneficiary.getPhone()).templateCode(template).messageBody(message)
             .status(NotificationStatus.QUEUED).build());
 }

 @org.springframework.context.event.EventListener
 public void onApplicationSubmitted(ApplicationSubmittedEvent event) {
     var app = applications.findApplication(event.applicationId());
     var beneficiary = beneficiaries.getBeneficiary(app.getBeneficiaryId());
     repository.save(BeneficiaryNotification.builder().applicationId(app.getId()).beneficiaryId(beneficiary.getId())
             .recipientPhone(beneficiary.getPhone()).templateCode("APPLICATION_SUBMITTED")
             .messageBody("Application " + app.getReferenceNumber() + " was submitted.")
             .status(NotificationStatus.QUEUED).build());
 }

 public BeneficiaryNotification markRead(UUID id, UUID beneficiaryId) {
     var notice = get(id);
     if (!beneficiaryId.equals(notice.getBeneficiaryId())) {
         throw new org.springframework.security.access.AccessDeniedException("Notification belongs to another beneficiary");
     }
     if (notice.getReadAt() == null) notice.setReadAt(java.time.LocalDateTime.now());
     return notice;
 }

 @Transactional(readOnly=true)
 public List<BeneficiaryNotification> listForBeneficiary(UUID beneficiaryId, UUID applicationId) {
     var preview = org.springframework.data.domain.PageRequest.of(0, 100);
     return applicationId == null ? repository.findByBeneficiaryIdOrderByCreatedAtDescIdDesc(beneficiaryId, preview)
             : repository.findByBeneficiaryIdAndApplicationIdOrderByCreatedAtDescIdDesc(beneficiaryId, applicationId, preview);
 }
 @Transactional(readOnly=true) public BeneficiaryNotification get(UUID id){return repository.findById(id).orElseThrow(()->new NotFoundException("BeneficiaryNotification",id));}
}
