package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.beneficiary.BeneficiaryRepository;
import com.sgdts.sgdts.notification.BeneficiaryNotificationRepository;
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
 @Mock ApplicationRepository applications; @Mock BeneficiaryRepository beneficiaries; @Mock BeneficiaryNotificationRepository notifications;
 @Mock VerificationTaskRepository tasks; @Mock OfficerNotificationRepository officerNotifications;
 NonComplianceService service; ComplianceRequirement requirement;
 @BeforeEach void setup(){service=new NonComplianceService(flags,requirements,audit,Clock.fixed(Instant.parse("2026-11-10T00:00:00Z"),ZoneId.of("Asia/Kolkata")),applications,beneficiaries,notifications,tasks,officerNotifications);requirement=ComplianceRequirement.builder().id(UUID.randomUUID()).applicationId(UUID.randomUUID()).description("Utilization statement").mandatory(true).build();when(flags.findActiveFlags(eq(requirement.getId()),any())).thenReturn(List.of());when(flags.save(any())).thenAnswer(i->i.getArgument(0));when(applications.findById(requirement.getApplicationId())).thenReturn(java.util.Optional.empty());when(tasks.findByApplicationId(requirement.getApplicationId())).thenReturn(List.of());}
 @ParameterizedTest @CsvSource({"1,LOW","6,LOW","7,MEDIUM","13,MEDIUM","14,HIGH","29,HIGH","30,CRITICAL"})
 void severityBoundariesAreInclusiveAtSevenFourteenAndThirtyDays(long days,String expected){
  service.createFlagForOverdue(requirement,days);
  ArgumentCaptor<NonComplianceFlag> captor=ArgumentCaptor.forClass(NonComplianceFlag.class);verify(flags).save(captor.capture());
  assertThat(captor.getValue().getSeverity()).isEqualTo(NonComplianceSeverity.valueOf(expected));
 }
}
