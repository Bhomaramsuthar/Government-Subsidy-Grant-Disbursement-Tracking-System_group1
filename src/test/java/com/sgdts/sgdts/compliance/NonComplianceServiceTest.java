package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.security.*;
import com.sgdts.sgdts.verification.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NonComplianceServiceTest {
 @Mock NonComplianceFlagRepository flags; @Mock ComplianceRequirementRepository requirements; @Mock OperationalAuditService audit;
 @Mock VerificationTaskRepository tasks; @Mock OfficerNotificationRepository officerNotifications;
 @Mock ApplicationAccessService access;
 NonComplianceService service; ComplianceRequirement requirement;
 @BeforeEach void setup(){service=new NonComplianceService(flags,requirements,audit,Clock.fixed(Instant.parse("2026-11-10T00:00:00Z"),ZoneId.of("Asia/Kolkata")),tasks,officerNotifications,access);requirement=ComplianceRequirement.builder().id(UUID.randomUUID()).applicationId(UUID.randomUUID()).description("Utilization statement").mandatory(true).build();lenient().when(flags.save(any())).thenAnswer(i->i.getArgument(0));}
 @ParameterizedTest @CsvSource({"1,LOW","6,LOW","7,MEDIUM","13,MEDIUM","14,HIGH","29,HIGH","30,CRITICAL"})
 void severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long days,String expected){
  service.createFlagForOverdue(requirement,days);
  ArgumentCaptor<NonComplianceFlag> captor=ArgumentCaptor.forClass(NonComplianceFlag.class);verify(flags).save(captor.capture());
  assertThat(captor.getValue().getSeverity()).isEqualTo(NonComplianceSeverity.valueOf(expected));
  assertThat(captor.getValue().getDaysOverdue()).isEqualTo(days);
 }

 @org.junit.jupiter.api.Test
 void updatesOneActiveFlagAndRecordsAuthorizedResolution() {
  var flag = NonComplianceFlag.builder().id(UUID.randomUUID()).requirementId(requirement.getId())
          .applicationId(requirement.getApplicationId()).severity(NonComplianceSeverity.LOW).build();
  when(flags.findActiveFlags(eq(requirement.getId()), any())).thenReturn(List.of(flag));
  assertThat(service.createFlagForOverdue(requirement, 14)).isSameAs(flag);
  assertThat(flag.getSeverity()).isEqualTo(NonComplianceSeverity.HIGH);
  verify(flags, never()).save(any());

  var auditor = new AccountPrincipal(UUID.randomUUID(), "auditor@example.test", SgdtsRole.AUDITOR, null, null);
  org.assertj.core.api.Assertions.assertThatThrownBy(() -> service.resolveFlag(flag.getId(), "Closed", auditor))
          .isInstanceOf(org.springframework.security.access.AccessDeniedException.class);
  var admin = new AccountPrincipal(UUID.randomUUID(), "admin@example.test", SgdtsRole.ADMINISTRATOR, null, null);
  requirement.setStatus(ComplianceStatus.VERIFIED);
  when(flags.findById(flag.getId())).thenReturn(java.util.Optional.of(flag));
  when(requirements.findById(requirement.getId())).thenReturn(java.util.Optional.of(requirement));
  assertThat(service.resolveFlag(flag.getId(), "Evidence verified", admin).getResolutionDetails()).isEqualTo("Evidence verified");
  verify(access).requireRead(requirement.getApplicationId(), admin);
 }
}
