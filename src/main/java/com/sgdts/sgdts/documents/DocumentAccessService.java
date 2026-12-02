package com.sgdts.sgdts.documents;
import com.sgdts.sgdts.security.*;import org.springframework.security.access.AccessDeniedException;import org.springframework.stereotype.Service;import lombok.RequiredArgsConstructor;import java.util.Locale;import java.util.Set;import java.util.UUID;
@Service @RequiredArgsConstructor
public class DocumentAccessService{
 private final ApplicationAccessService applications;
 private static final Set<String> FINANCE_MARKERS=Set.of("BANK","FINANCE","PAYMENT","UTILIZATION","VOUCHER");
 public void requireRead(UUID applicationId,String category,AccountPrincipal actor){
  if(actor==null)throw new AccessDeniedException("Authentication is required to access documents");
  if(actor.role()==SgdtsRole.ADMINISTRATOR||actor.role()==SgdtsRole.AUDITOR)throw new AccessDeniedException("This account has no assigned document-access scope");
  applications.requireRead(applicationId,actor);
  if (category != null && !categoryVisible(category, actor)) {
      throw new AccessDeniedException("Document category is outside this officer's review scope");
  }
 }
 public void requireUpload(UUID applicationId,String category,AccountPrincipal actor){
  if(actor==null)throw new AccessDeniedException("Authentication is required");
  if(actor.role()==SgdtsRole.BENEFICIARY){applications.requireBeneficiary(applicationId,actor);return;}
  if(actor.role()==SgdtsRole.FIELD_VERIFICATION_OFFICER||actor.role()==SgdtsRole.DISTRICT_OFFICER){applications.requireRead(applicationId,actor);requireRead(applicationId,category,actor);return;}
  throw new AccessDeniedException("This role cannot upload application documents");
 }
 public void requireReview(UUID applicationId,String category,AccountPrincipal actor){
  if(actor==null||actor.role()==SgdtsRole.BENEFICIARY||actor.role()==SgdtsRole.ADMINISTRATOR||actor.role()==SgdtsRole.AUDITOR)throw new AccessDeniedException("This role cannot review application documents");
  requireRead(applicationId,category,actor);
 }
 public boolean categoryVisible(String category, AccountPrincipal actor) {
     if (actor == null) return false;
     boolean financial = category != null && FINANCE_MARKERS.stream()
             .anyMatch(marker -> category.toUpperCase(Locale.ROOT).contains(marker));
     return switch (actor.role()) {
         case BENEFICIARY -> true;
         case FINANCE_OFFICER -> financial;
         case ADMINISTRATOR, AUDITOR -> false;
         default -> !financial;
     };
 }
}
