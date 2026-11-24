package com.pip.studio.module.inspiration.service.ops;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.module.audit.service.AuditLogService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationRetentionSchedulerServiceTest {

    @Mock
    private HotspotRetentionService retentionService;
    @Mock
    private AuditLogService auditLogService;

    @Test
    void successfulCleanupWritesQueryableSystemMaintenanceEvidence() {
        when(retentionService.cleanupDefault()).thenReturn(new HotspotRetentionService.RetentionCleanupResult(
                2, 3, 4, 1, 5, 6, false, false
        ));
        InspirationRetentionSchedulerService service = new InspirationRetentionSchedulerService(
                retentionService,
                auditLogService
        );

        service.cleanupExpiredHistory();

        ArgumentCaptor<JsonNode> summary = ArgumentCaptor.forClass(JsonNode.class);
        verify(auditLogService).recordSystemMaintenanceAction(
                eq("inspiration_retention"),
                eq("retention_cleanup"),
                eq("succeeded"),
                eq("200"),
                summary.capture()
        );
        assertThat(summary.getValue().path("totalDeleted").asInt()).isEqualTo(21);
        assertThat(summary.getValue().path("failureEvidenceObjectCount").asInt()).isEqualTo(6);
    }

    @Test
    void skippedCleanupDoesNotWriteFalseSuccessEvidence() {
        when(retentionService.cleanupDefault()).thenReturn(new HotspotRetentionService.RetentionCleanupResult(
                0, 0, 0, 0, 0, 0, true, true
        ));
        InspirationRetentionSchedulerService service = new InspirationRetentionSchedulerService(
                retentionService,
                auditLogService
        );

        service.cleanupExpiredHistory();

        verify(auditLogService, never()).recordSystemMaintenanceAction(
                eq("inspiration_retention"),
                eq("retention_cleanup"),
                eq("succeeded"),
                eq("200"),
                org.mockito.ArgumentMatchers.any()
        );
    }

    @Test
    void failedCleanupWritesStableFailureEvidence() {
        when(retentionService.cleanupDefault()).thenThrow(new IllegalStateException("database unavailable"));
        InspirationRetentionSchedulerService service = new InspirationRetentionSchedulerService(
                retentionService,
                auditLogService
        );

        service.cleanupExpiredHistory();

        verify(auditLogService).recordSystemMaintenanceAction(
                eq("inspiration_retention"),
                eq("retention_cleanup"),
                eq("failed"),
                eq("retention_cleanup_failed"),
                org.mockito.ArgumentMatchers.argThat(summary ->
                        "IllegalStateException".equals(summary.path("errorType").asText()))
        );
    }
}
