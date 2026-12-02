package com.sgdts.sgdts.verification;

import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EscalationSchedulerTest {
    @Test
    void failureLeavesReminderBranchAvailableAndNextRunRecovers() {
        var service = mock(EscalationService.class);
        var scheduler = new EscalationScheduler(service);
        when(service.escalateOverdueTasks()).thenThrow(new IllegalStateException()).thenReturn(1);

        scheduler.runEscalation();
        assertThat(scheduler.getLastOutcome()).isEqualTo("FAILED");
        verify(service).notifyUpcomingDeadlines(any());
        assertThat(MDC.get("correlationId")).isNull();

        scheduler.runEscalation();
        assertThat(scheduler.getLastOutcome()).isEqualTo("SUCCESS");
        verify(service, times(2)).notifyUpcomingDeadlines(any());
    }
}
