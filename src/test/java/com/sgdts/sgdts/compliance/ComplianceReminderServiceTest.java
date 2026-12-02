package com.sgdts.sgdts.compliance;

import com.sgdts.sgdts.application.ApplicationRepository;
import com.sgdts.sgdts.audit.OperationalAuditService;
import com.sgdts.sgdts.beneficiary.BeneficiaryRepository;
import com.sgdts.sgdts.notification.BeneficiaryNotificationRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.time.*;
import java.util.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ComplianceReminderServiceTest {
    @Mock ComplianceRequirementRepository requirements;
    @Mock ComplianceReminderLogRepository logs;
    @Mock ApplicationRepository applications;
    @Mock BeneficiaryRepository beneficiaries;
    @Mock BeneficiaryNotificationRepository notifications;
    @Mock OperationalAuditService audit;
    Clock clock=Clock.fixed(Instant.parse("2026-11-10T10:00:00Z"),ZoneId.of("Asia/Kolkata"));
    ComplianceReminderService service;

    @BeforeEach void setup(){service=new ComplianceReminderService(requirements,logs,new InAppComplianceReminderDelivery(applications,beneficiaries,notifications),audit,clock);}

    @Test void createsSevenDayDueTodayAndOverdueRecordsWithDistinctIdempotencyDates(){
        var seven=requirement(LocalDate.now(clock).plusDays(7));
        var today=requirement(LocalDate.now(clock));
        var overdue=requirement(LocalDate.now(clock).minusDays(5));
        when(requirements.findByDueDateAndStatusNotIn(any(LocalDate.class),anyCollection())).thenAnswer(i->{LocalDate d=i.getArgument(0);return d.equals(seven.getDueDate())?List.of(seven):d.equals(today.getDueDate())?List.of(today):List.of();});
        when(requirements.findByDueDateLessThanAndStatusNotIn(eq(LocalDate.now(clock)),anyCollection())).thenReturn(List.of(overdue));
        when(logs.existsByRequirementIdAndReminderTypeAndScheduledDate(any(),anyString(),any())).thenReturn(false);
        when(applications.findById(any())).thenReturn(Optional.empty());
        when(logs.saveAndFlush(any())).thenAnswer(i->i.getArgument(0));
        assertThat(service.processReminders()).isEqualTo(3);
        verify(logs).saveAndFlush(argThat(x->x.getReminderType().equals("7_DAYS_BEFORE")&&x.getDeliveryStatus().equals("FAILED")));
        verify(logs).saveAndFlush(argThat(x->x.getReminderType().equals("DUE_TODAY")));
        verify(logs).saveAndFlush(argThat(x->x.getReminderType().equals("OVERDUE")));
        verify(notifications,never()).save(any());
    }

    @Test void skipsPreviouslyQueuedReminder(){
        var due=requirement(LocalDate.now(clock).plusDays(3));
        lenient().when(requirements.findByDueDateAndStatusNotIn(any(LocalDate.class),anyCollection())).thenAnswer(i->((LocalDate)i.getArgument(0)).equals(due.getDueDate())?List.of(due):List.of());
        lenient().when(requirements.findByDueDateLessThanAndStatusNotIn(any(LocalDate.class),anyCollection())).thenReturn(List.of());
        when(logs.existsByRequirementIdAndReminderTypeAndScheduledDate(due.getId(),"3_DAYS_BEFORE",due.getDueDate())).thenReturn(true);
        assertThat(service.processReminders()).isZero();
        verify(logs,never()).saveAndFlush(any());
    }

    @Test void doesNotRemindVerifiedOrWaivedRequirements(){
        when(requirements.findByDueDateAndStatusNotIn(any(LocalDate.class),anyCollection())).thenReturn(List.of());
        when(requirements.findByDueDateLessThanAndStatusNotIn(any(LocalDate.class),anyCollection())).thenReturn(List.of());
        assertThat(service.processReminders()).isZero();
        verifyNoInteractions(notifications);
    }

    @Test void retriesFailedInboxDeliveryUsingTheExistingReminder() {
        var req = requirement(LocalDate.now(clock));
        var failed = ComplianceReminderLog.builder().requirementId(req.getId()).id(UUID.randomUUID())
                .reminderType("DUE_TODAY").message("Due today").deliveryAttemptCount(1).deliveryStatus("FAILED").build();
        var recipient = com.sgdts.sgdts.beneficiary.Beneficiary.builder().id(UUID.randomUUID()).phone("9999999999").build();
        var app = com.sgdts.sgdts.application.GrantApplication.builder().beneficiaryId(recipient.getId()).build();
        when(logs.findTop100ByDeliveryStatusOrderByLastDeliveryAttemptAtAsc("FAILED")).thenReturn(List.of(failed));
        when(requirements.findById(req.getId())).thenReturn(Optional.of(req));
        when(applications.findById(req.getApplicationId())).thenReturn(Optional.of(app));
        when(beneficiaries.findById(recipient.getId())).thenReturn(Optional.of(recipient));
        service.processReminders();
        assertThat(failed.getDeliveryAttemptCount()).isEqualTo(2);
        assertThat(failed.getDeliveryStatus()).isEqualTo("IN_APP_QUEUED");
        verify(notifications).save(any());
        verify(logs, never()).saveAndFlush(any());
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(ints = {1, 3})
    void createsAdvanceReminders(int days) {
        var req = requirement(LocalDate.now(clock).plusDays(days));
        when(requirements.findByDueDateAndStatusNotIn(any(LocalDate.class), anyCollection()))
                .thenAnswer(invocation -> req.getDueDate().equals(invocation.getArgument(0)) ? List.of(req) : List.of());
        when(logs.saveAndFlush(any())).thenAnswer(invocation -> invocation.getArgument(0));
        assertThat(service.processReminders()).isEqualTo(1);
        verify(logs).saveAndFlush(argThat(log -> log.getReminderType().equals(days + "_DAYS_BEFORE")));
    }

    private ComplianceRequirement requirement(LocalDate date){return ComplianceRequirement.builder().id(UUID.randomUUID()).applicationId(UUID.randomUUID()).title("Supporting evidence").description("Supporting evidence").dueDate(date).status(ComplianceStatus.PENDING).build();}
}
