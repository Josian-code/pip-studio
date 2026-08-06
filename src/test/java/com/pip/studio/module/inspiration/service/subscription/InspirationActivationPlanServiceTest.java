package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationActivationPlanRow;
import com.pip.studio.module.inspiration.model.form.InspirationActivationBatchForm;
import com.pip.studio.module.inspiration.model.form.InspirationActivationCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationActivationTargetForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCancelForm;
import com.pip.studio.module.inspiration.model.form.InspirationFollowCreateForm;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationBatchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationProgressVO;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationActivationPlanServiceTest {

    @Mock
    private TbInspirationUserFollowMapper followMapper;
    @Mock
    private InspirationFollowService followService;
    @Mock
    private WorkspaceService workspaceService;

    private InspirationActivationPlanService service;

    @BeforeEach
    void setUp() {
        Clock clock = Clock.fixed(Instant.parse("2026-07-15T10:00:00Z"), ZoneOffset.UTC);
        service = new InspirationActivationPlanService(
                followMapper,
                followService,
                workspaceService,
                clock
        );
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
    }

    @Test
    void batchCreateReusesPlanIdAndIsolatesInvalidChannel() {
        when(followMapper.listActivationPlanRows(10L, 20L, "activation_import_001"))
                .thenReturn(List.of());
        when(followService.create(any(), any(InspirationFollowCreateForm.class)))
                .thenAnswer(invocation -> {
                    InspirationFollowCreateForm form = invocation.getArgument(1);
                    if (Long.valueOf(102L).equals(form.getTargetId())) {
                        throw new BusinessException(Code.RESOURCE_NOT_FOUND);
                    }
                    return null;
                });
        InspirationActivationBatchForm form = new InspirationActivationBatchForm();
        form.setActivationPlanId("activation_import_001");
        form.setTargets(List.of(
                target(101L, "article"),
                target(102L, "video"),
                target(101L, "article")
        ));

        InspirationActivationBatchVO result = service.create(context(), form);

        assertThat(result.getActivationPlanId()).isEqualTo("activation_import_001");
        assertThat(result.getRequestedCount()).isEqualTo(3);
        assertThat(result.getAcceptedCount()).isEqualTo(1);
        assertThat(result.getFailedCount()).isEqualTo(2);
        assertThat(result.getFailures())
                .extracting(item -> item.getChannelId() + ":" + item.getReason())
                .contains("101:duplicate_channel")
                .anyMatch(value -> value.startsWith("102:"));
        ArgumentCaptor<InspirationFollowCreateForm> requestCaptor =
                ArgumentCaptor.forClass(InspirationFollowCreateForm.class);
        verify(followService, times(2)).create(any(), requestCaptor.capture());
        assertThat(requestCaptor.getAllValues())
                .allSatisfy(request -> assertThat(request.getActivationPlanId())
                        .isEqualTo("activation_import_001"));
    }

    @Test
    void progressAggregatesTerminalRunningAndPendingRows() {
        List<InspirationActivationPlanRow> rows = List.of(
                row(1L, "active", "ready", false, "succeeded", 11L, "2026-07-15T09:00:00"),
                row(2L, "active", "failed", true, "failed", 12L, "2026-07-15T09:10:00"),
                row(3L, "inactive", "cancelled", false, "", null, "2026-07-15T09:20:00"),
                row(4L, "active", "waiting_activation", false, "running", 14L, "2026-07-15T09:30:00"),
                row(5L, "active", "waiting_activation", false, "", null, "2026-07-15T09:40:00")
        );
        when(followMapper.listActivationPlanRows(10L, 20L, "activation_import_002"))
                .thenReturn(rows);

        InspirationActivationProgressVO result =
                service.progress(context(), "activation_import_002");

        assertThat(result.getStatus()).isEqualTo("running");
        assertThat(result.getTotalCount()).isEqualTo(5);
        assertThat(result.getCompletedCount()).isEqualTo(1);
        assertThat(result.getFailedCount()).isEqualTo(1);
        assertThat(result.getCancelledCount()).isEqualTo(1);
        assertThat(result.getRunningCount()).isEqualTo(1);
        assertThat(result.getPendingCount()).isEqualTo(1);
        assertThat(result.getProgressPercent()).isEqualTo(60);
        assertThat(result.getEstimatedRemainingSeconds()).isEqualTo(3600L);
        assertThat(result.getFinished()).isFalse();
    }

    @Test
    void cancelOnlyRemovesUnfinishedActivationFollows() {
        InspirationActivationPlanRow completed =
                row(1L, "active", "ready", false, "succeeded", 11L, "2026-07-15T09:00:00");
        InspirationActivationPlanRow pending =
                row(2L, "active", "waiting_activation", false, "", null, "2026-07-15T09:10:00");
        InspirationActivationPlanRow running =
                row(3L, "active", "waiting_activation", false, "running", 13L, "2026-07-15T09:20:00");
        InspirationActivationPlanRow cancelledPending =
                row(2L, "inactive", "cancelled", false, "canceled", 12L, "2026-07-15T09:10:00");
        InspirationActivationPlanRow cancelledRunning =
                row(3L, "inactive", "cancelled", false, "canceled", 13L, "2026-07-15T09:20:00");
        when(followMapper.listActivationPlanRows(10L, 20L, "activation_import_003"))
                .thenReturn(
                        List.of(completed, pending, running),
                        List.of(completed, cancelledPending, cancelledRunning)
                );
        InspirationActivationCancelForm form = new InspirationActivationCancelForm();
        form.setActivationPlanId("activation_import_003");

        InspirationActivationProgressVO result = service.cancel(context(), form);

        ArgumentCaptor<InspirationFollowCancelForm> cancelCaptor =
                ArgumentCaptor.forClass(InspirationFollowCancelForm.class);
        verify(followService, times(2)).cancel(any(), cancelCaptor.capture());
        assertThat(cancelCaptor.getAllValues())
                .extracting(InspirationFollowCancelForm::getFollowId)
                .containsExactly(2L, 3L);
        assertThat(result.getCompletedCount()).isEqualTo(1);
        assertThat(result.getCancelledCount()).isEqualTo(2);
        assertThat(result.getFinished()).isTrue();
    }

    private InspirationActivationTargetForm target(Long channelId, String type) {
        InspirationActivationTargetForm target = new InspirationActivationTargetForm();
        target.setChannelId(channelId);
        target.setInspirationType(type);
        return target;
    }

    private InspirationActivationPlanRow row(
            Long followId,
            String followStatus,
            String activationStatus,
            boolean manualRequired,
            String collectStatus,
            Long collectRecordId,
            String followedTime
    ) {
        InspirationActivationPlanRow row = new InspirationActivationPlanRow();
        row.setFollowId(followId);
        row.setChannelId(100L + followId);
        row.setFollowStatus(followStatus);
        row.setFollowedTime(LocalDateTime.parse(followedTime));
        row.setChannelKey("channel-" + followId);
        row.setManualRequired(manualRequired);
        row.setChannelMetaJson(
                "{\"collectionRuntime\":{\"activationStatus\":\"" + activationStatus + "\"}}"
        );
        row.setCollectRecordId(collectRecordId);
        row.setCollectStatus(collectStatus);
        row.setCollectFinishedTime(
                collectRecordId == null ? null : LocalDateTime.parse(followedTime).plusMinutes(1)
        );
        return row;
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .requestSource("web")
                .traceId("test")
                .build();
    }
}
