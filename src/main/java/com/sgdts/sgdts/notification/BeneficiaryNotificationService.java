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

 @Transactional(readOnly=true) public List<BeneficiaryNotification> list(UUID applicationId){
  if(applicationId!=null) return repository.findByApplicationIdOrderByCreatedAtDesc(applicationId);
  return repository.findAllByOrderByCreatedAtDesc();
 }
 @Transactional(readOnly=true) public List<BeneficiaryNotification> listForBeneficiary(UUID beneficiaryId){return repository.findByBeneficiaryIdOrderByCreatedAtDesc(beneficiaryId);}
 @Transactional(readOnly=true) public BeneficiaryNotification get(UUID id){return repository.findById(id).orElseThrow(()->new NotFoundException("BeneficiaryNotification",id));}
}
