package com.pip.studio.module.execution.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.dto.HotspotSourceValidationResult;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.scheduling.TaskScheduler;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotRefreshJobServiceTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    @Mock
    private TbJobMapper jobMapper;

    @Mock
    private HotspotRefreshOrchestrationService orchestrationService;

    @Mock
    private JobCenterService jobCenterService;

    @Mock
    private JobPlatformFactService jobPlatformFactService;

    @Mock
    private JobQueueDispatchService jobQueueDispatchService;

    @Test
    void busyRefreshConcurrencyImmediatelyRequeuesJob() {
        TbJob queued = task(91L, """
                {"action":"refreshHotspotChannel","channel_key":"same-domain-channel"}
                """);
        queued.setStatus("queued");
        when(jobMapper.selectById(91L)).thenReturn(queued);
        when(orchestrationService.tryAcquireRefreshExecutionPermit("same-domain-channel"))
                .thenReturn(HotspotRateLimitService.RefreshExecutionPermit.busy("refresh_domain_concurrency"));

        boolean handled = service().handleQueuedJob(91L);

        assertThat(handled).isFalse();
        verifyNoInteractions(jobCenterService);
        verify(jobQueueDispatchService).enqueue(queued);
    }

    @Test
    @SuppressWarnings("unchecked")
    void claimedJobRenewsLeaseUntilExecutionFinishes() {
        TbJob queued = task(97L, """
                {"action":"refreshHotspotChannel","channel_key":"heartbeat-feed"}
                """);
        queued.setStatus("queued");
        TbJob claimed = task(97L, queued.getInputJson());
        claimed.setStatus("running");
        TbJob latest = task(97L, queued.getInputJson());
        latest.setStatus("running");
        TbJob persisted = task(97L, queued.getInputJson());
        persisted.setStatus("running");
        when(jobMapper.selectById(97L)).thenReturn(queued, latest, persisted);
        when(orchestrationService.tryAcquireRefreshExecutionPermit("heartbeat-feed"))
                .thenReturn(HotspotRateLimitService.RefreshExecutionPermit.localOnly());
        when(jobCenterService.claimQueuedJobById(
                eq(97L),
                eq(List.of("hotspot_global_refresh")),
                anyString(),
                eq("正在刷新热点"),
                eq(900),
                eq(true)
        )).thenReturn(claimed);
        when(jobCenterService.renewRunningJobLease(
                eq(97L),
                anyString(),
                eq(claimed.getExecutionToken()),
                eq(900)
        )).thenReturn(true);
        when(jobMapper.finishRunningHotspotJob(
                eq(97L),
                eq(claimed.getWorkerId()),
                eq(claimed.getExecutionToken()),
                eq("completed"),
                anyString(),
                anyString(),
                anyString()
        )).thenReturn(1);
        when(orchestrationService.refreshSource(
                any(HotspotCollectExecutionContext.class),
                eq("heartbeat-feed"),
                any(BooleanSupplier.class)
        )).thenReturn(HotspotRefreshVO.builder().ok(true).channelCount(1).build());
        TaskScheduler scheduler = mock(TaskScheduler.class);
        ScheduledFuture future = mock(ScheduledFuture.class);
        ArgumentCaptor<Runnable> heartbeatCaptor = ArgumentCaptor.forClass(Runnable.class);
        when(scheduler.scheduleAtFixedRate(
                heartbeatCaptor.capture(),
                any(Instant.class),
                any(Duration.class)
        )).thenReturn(future);
        HotspotRefreshJobService service = service();
        service.setJobLeaseHeartbeatScheduler(scheduler);

        boolean handled = service.handleQueuedJob(97L);
        heartbeatCaptor.getValue().run();

        assertThat(handled).isTrue();
        verify(jobCenterService).renewRunningJobLease(
                eq(97L),
                anyString(),
                eq(claimed.getExecutionToken()),
                eq(900)
        );
        verify(future).cancel(false);
    }

    @Test
    void channelLessJobFailsInsteadOfSeriallyRefreshingAllChannels() throws Exception {
        TbJob task = task(92L, """
                {"action":"refreshGlobalHotspots","user_id":100,"workspace_id":11}
                """);
        TbJob latest = task(92L, task.getInputJson());
        TbJob persisted = task(92L, task.getInputJson());
        when(jobMapper.selectById(92L)).thenReturn(latest, persisted);
        when(jobMapper.finishRunningHotspotJob(
                eq(92L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("failed"),
                anyString(),
                anyString(),
                anyString()
        )).thenReturn(1);

        service().executeClaimedJob(task);

        verifyNoInteractions(orchestrationService);
        ArgumentCaptor<String> outputCaptor = ArgumentCaptor.forClass(String.class);
        verify(jobMapper).finishRunningHotspotJob(
                eq(92L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("failed"),
                outputCaptor.capture(),
                anyString(),
                anyString()
        );
        JsonNode output = OBJECT_MAPPER.readTree(outputCaptor.getValue());
        assertThat(output.path("error").asText()).contains("必须绑定单个渠道");
    }

    @Test
    void singleChannelJobPassesRealExecutionContextToOrchestration() throws Exception {
        TbJob task = task(93L, """
                {"action":"refreshHotspotChannel","user_id":100,"workspace_id":11,"channel_key":"producthunt-today"}
                """);
        task.setWorkspaceId(11L);
        task.setUserId(99L);
        TbJob latest = task(93L, task.getInputJson());
        TbJob persisted = task(93L, task.getInputJson());
        persisted.setType(task.getType());
        when(jobMapper.selectById(93L)).thenReturn(latest, latest, persisted);
        when(jobMapper.finishRunningHotspotJob(
                eq(93L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("completed"),
                anyString(),
                anyString(),
                anyString()
        )).thenReturn(1);
        when(orchestrationService.refreshSource(
                any(HotspotCollectExecutionContext.class),
                eq("producthunt-today"),
                any(BooleanSupplier.class)
        ))
                .thenReturn(HotspotRefreshVO.builder()
                        .ok(true)
                        .message("热点来源 Product Hunt 刷新完成")
                        .count(1)
                        .refreshedCount(1)
                        .channelCount(1)
                        .build());

        service().executeClaimedJob(task);

        ArgumentCaptor<HotspotCollectExecutionContext> contextCaptor =
                ArgumentCaptor.forClass(HotspotCollectExecutionContext.class);
        verify(orchestrationService).refreshSource(
                contextCaptor.capture(),
                eq("producthunt-today"),
                any(BooleanSupplier.class)
        );
        HotspotCollectExecutionContext context = contextCaptor.getValue();
        assertThat(context.jobId()).isEqualTo(93L);
        assertThat(context.executionToken()).isEqualTo(task.getExecutionToken());
        assertThat(context.workspaceId()).isEqualTo(11L);
        assertThat(context.operatorUserId()).isEqualTo(99L);
        assertThat(context.normalizedTriggerType()).isEqualTo("manual");

        ArgumentCaptor<String> outputCaptor = ArgumentCaptor.forClass(String.class);
        verify(jobMapper).finishRunningHotspotJob(
                eq(93L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("completed"),
                outputCaptor.capture(),
                anyString(),
                anyString()
        );
        JsonNode output = OBJECT_MAPPER.readTree(outputCaptor.getValue());
        assertThat(output.path("refreshScope").asText()).isEqualTo("channel");
        assertThat(output.path("channelKey").asText()).isEqualTo("producthunt-today");
        assertThat(output.has("sourceKey")).isFalse();
        assertThat(output.has("sourceCount")).isFalse();
    }

    @Test
    void validationJobWritesOnlyDiagnosticOutputAndNeverRefreshesFacts() throws Exception {
        TbJob task = task(99L, """
                {"action":"validateHotspotChannel","source":"manual","user_id":100,"workspace_id":11,"channel_key":"validation-feed"}
                """);
        task.setWorkspaceId(11L);
        task.setUserId(99L);
        TbJob latest = task(99L, task.getInputJson());
        TbJob persisted = task(99L, task.getInputJson());
        when(jobMapper.selectById(99L)).thenReturn(latest, persisted);
        when(jobMapper.finishRunningHotspotJob(
                eq(99L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("completed"),
                anyString(),
                anyString(),
                anyString()
        )).thenReturn(1);
        when(orchestrationService.validateSource(
                any(HotspotCollectExecutionContext.class),
                eq("validation-feed"),
                any(BooleanSupplier.class)
        )).thenReturn(new HotspotSourceValidationResult(
                "validation-feed",
                "验证渠道",
                true,
                "验证通过",
                200,
                3,
                false,
                false,
                "",
                "",
                "",
                "digest",
                "{}",
                "{}",
                128L,
                20L,
                "2026-08-02T14:00:00Z"
        ));

        service().executeClaimedJob(task);

        verify(orchestrationService).validateSource(
                any(HotspotCollectExecutionContext.class),
                eq("validation-feed"),
                any(BooleanSupplier.class)
        );
        verify(orchestrationService, org.mockito.Mockito.never()).refreshSource(
                any(HotspotCollectExecutionContext.class),
                anyString(),
                any(BooleanSupplier.class)
        );
        ArgumentCaptor<String> outputCaptor = ArgumentCaptor.forClass(String.class);
        verify(jobMapper).finishRunningHotspotJob(
                eq(99L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("completed"),
                outputCaptor.capture(),
                anyString(),
                anyString()
        );
        JsonNode output = OBJECT_MAPPER.readTree(outputCaptor.getValue());
        assertThat(output.path("taskAction").asText()).isEqualTo("validate");
        assertThat(output.path("validationStatus").asText()).isEqualTo("passed");
        assertThat(output.path("factsWritten").asBoolean()).isFalse();
    }

    @Test
    void scheduledSingleChannelJobKeepsScheduleTrigger() {
        TbJob task = task(94L, """
                {"action":"refreshHotspotChannel","source":"schedule","channel_key":"github-trending"}
                """);
        task.setWorkspaceId(12L);
        task.setUserId(101L);
        TbJob latest = task(94L, task.getInputJson());
        TbJob persisted = task(94L, task.getInputJson());
        when(jobMapper.selectById(94L)).thenReturn(latest, latest, persisted);
        when(jobMapper.finishRunningHotspotJob(
                eq(94L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("completed"),
                anyString(),
                anyString(),
                anyString()
        )).thenReturn(1);
        when(orchestrationService.refreshSource(
                any(HotspotCollectExecutionContext.class),
                eq("github-trending"),
                any(BooleanSupplier.class)
        ))
                .thenReturn(HotspotRefreshVO.builder().ok(true).channelCount(1).build());

        service().executeClaimedJob(task);

        ArgumentCaptor<HotspotCollectExecutionContext> contextCaptor =
                ArgumentCaptor.forClass(HotspotCollectExecutionContext.class);
        verify(orchestrationService).refreshSource(
                contextCaptor.capture(),
                eq("github-trending"),
                any(BooleanSupplier.class)
        );
        assertThat(contextCaptor.getValue().normalizedTriggerType()).isEqualTo("schedule");
    }

    @Test
    void failedChannelRefreshMarksJobFailedInsteadOfCompleted() throws Exception {
        TbJob task = task(95L, """
                {"action":"refreshHotspotChannel","source":"retry","channel_key":"unstable-feed"}
                """);
        task.setWorkspaceId(12L);
        task.setUserId(101L);
        TbJob latest = task(95L, task.getInputJson());
        TbJob persisted = task(95L, task.getInputJson());
        when(jobMapper.selectById(95L)).thenReturn(latest, latest, persisted);
        when(jobMapper.finishRunningHotspotJob(
                eq(95L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("failed"),
                anyString(),
                anyString(),
                anyString()
        )).thenReturn(1);
        when(orchestrationService.refreshSource(
                any(HotspotCollectExecutionContext.class),
                eq("unstable-feed"),
                any(BooleanSupplier.class)
        ))
                .thenReturn(HotspotRefreshVO.builder()
                        .ok(true)
                        .message("渠道采集失败，已进入退避")
                        .channelCount(1)
                        .failedCount(1)
                        .partial(true)
                        .build());

        service().executeClaimedJob(task);

        ArgumentCaptor<String> outputCaptor = ArgumentCaptor.forClass(String.class);
        verify(jobMapper).finishRunningHotspotJob(
                eq(95L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("failed"),
                outputCaptor.capture(),
                anyString(),
                anyString()
        );
        JsonNode output = OBJECT_MAPPER.readTree(outputCaptor.getValue());
        assertThat(output.path("failedCount").asInt()).isEqualTo(1);
        assertThat(output.path("partial").asBoolean()).isTrue();
    }

    @Test
    void canceledChannelRefreshMarksJobCanceled() throws Exception {
        TbJob task = task(96L, """
                {"action":"refreshHotspotChannel","source":"manual","channel_key":"cancel-feed"}
                """);
        task.setWorkspaceId(12L);
        task.setUserId(101L);
        TbJob latest = task(96L, task.getInputJson());
        TbJob persisted = task(96L, task.getInputJson());
        when(jobMapper.selectById(96L)).thenReturn(latest, persisted);
        when(jobMapper.finishRunningHotspotJob(
                eq(96L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("canceled"),
                anyString(),
                anyString(),
                anyString()
        )).thenReturn(1);
        when(orchestrationService.refreshSource(
                any(HotspotCollectExecutionContext.class),
                eq("cancel-feed"),
                any(BooleanSupplier.class)
        )).thenReturn(HotspotRefreshVO.builder()
                .ok(true)
                .message("资讯渠道 cancel-feed 采集任务已取消。")
                .channelCount(1)
                .partial(true)
                .canceled(true)
                .build());

        service().executeClaimedJob(task);

        ArgumentCaptor<String> outputCaptor = ArgumentCaptor.forClass(String.class);
        verify(jobMapper).finishRunningHotspotJob(
                eq(96L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("canceled"),
                outputCaptor.capture(),
                anyString(),
                anyString()
        );
        JsonNode output = OBJECT_MAPPER.readTree(outputCaptor.getValue());
        assertThat(output.path("canceled").asBoolean()).isTrue();
    }

    @Test
    void staleWorkerCannotPublishJobFinalFacts() {
        TbJob task = task(98L, """
                {"action":"refreshHotspotChannel","source":"schedule","channel_key":"stale-feed"}
                """);
        TbJob latest = task(98L, task.getInputJson());
        when(jobMapper.selectById(98L)).thenReturn(latest);
        when(orchestrationService.refreshSource(
                any(HotspotCollectExecutionContext.class),
                eq("stale-feed"),
                any(BooleanSupplier.class)
        )).thenReturn(HotspotRefreshVO.builder().ok(true).channelCount(1).build());
        when(jobMapper.finishRunningHotspotJob(
                eq(98L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("completed"),
                anyString(),
                anyString(),
                anyString()
        )).thenReturn(0);

        service().executeClaimedJob(task);

        verify(jobMapper).finishRunningHotspotJob(
                eq(98L),
                eq(task.getWorkerId()),
                eq(task.getExecutionToken()),
                eq("completed"),
                anyString(),
                anyString(),
                anyString()
        );
        verifyNoInteractions(jobPlatformFactService);
    }

    @ParameterizedTest
    @CsvSource({
            "1,0,0,false,false,completed",
            "0,0,0,false,false,failed",
            "1,1,0,false,false,failed",
            "1,0,1,false,false,failed",
            "1,0,0,true,false,failed",
            "0,0,0,true,true,canceled"
    })
    void repairUsesRecoveryExecutionAndNeverReportsIncompleteWorkAsSuccess(
            int refreshed, int skipped, int cooldown, boolean partial, boolean canceled, String status
    ) throws Exception {
        TbJob task = task(100L, """
                {"action":"recoverHotspotChannel","source":"retry","channel_key":"repair-feed","channel_id":71}
                """);
        when(jobMapper.selectById(100L)).thenReturn(task);
        when(jobMapper.finishRunningHotspotJob(eq(100L), anyString(), anyString(), eq(status),
                anyString(), anyString(), anyString())).thenReturn(1);
        when(orchestrationService.recoverSource(any(), eq("repair-feed"), any())).thenReturn(
                HotspotRefreshVO.builder().ok(true).refreshedCount(refreshed).skippedCount(skipped)
                        .cooldownCount(cooldown).partial(partial).canceled(canceled).build());
        service().executeClaimedJob(task);
        var context = ArgumentCaptor.forClass(HotspotCollectExecutionContext.class);
        verify(orchestrationService).recoverSource(context.capture(), eq("repair-feed"), any());
        assertThat(context.getValue().channelId()).isEqualTo(71L);
        assertThat(context.getValue().normalizedTriggerType()).isEqualTo("retry");
        verify(orchestrationService, org.mockito.Mockito.never()).refreshSource(any(), anyString(), any());
        var output = ArgumentCaptor.forClass(String.class);
        verify(jobMapper).finishRunningHotspotJob(eq(100L), anyString(), anyString(), eq(status),
                output.capture(), anyString(), anyString());
        assertThat(OBJECT_MAPPER.readTree(output.getValue()).path("taskAction").asText()).isEqualTo("recover");
    }

    private HotspotRefreshJobService service() {
        return new HotspotRefreshJobService(
                jobMapper,
                orchestrationService,
                jobCenterService,
                jobPlatformFactService,
                jobQueueDispatchService
        );
    }

    @ParameterizedTest
    @CsvSource({
            "validateAndEnableHotspotChannel,1,0,false,false,completed,true",
            "validateAndEnableHotspotChannel,0,0,false,false,failed,false",
            "validateAndEnableHotspotChannel,1,1,false,false,failed,false",
            "validateAndEnableHotspotChannel,1,0,true,false,failed,false",
            "validateAndEnableHotspotChannel,1,0,false,true,canceled,false",
            "adminCollectHotspotChannel,1,0,false,false,completed,false"
    })
    void administratorCollectionUsesRealActorAndOnlyEnablesAfterCompleteSuccess(
            String action, int refreshed, int failed, boolean partial, boolean canceled, String status, boolean enabled
    ) {
        var management = mock(com.pip.studio.module.inspiration.service.admin.InspirationAdminChannelManagementService.class);
        var service = service();
        service.setChannelManagementService(management);
        TbJob task = task(201L, "{\"action\":\"" + action
                + "\",\"channel_key\":\"workspace-feed\",\"channel_id\":71,\"user_id\":999}");
        task.setUserId(9L);
        when(jobMapper.selectById(201L)).thenReturn(task);
        when(orchestrationService.collectAdminSource(any(), eq("workspace-feed"), any()))
                .thenReturn(HotspotRefreshVO.builder().ok(true).refreshedCount(refreshed)
                        .failedCount(failed).partial(partial).canceled(canceled).build());
        service.executeClaimedJob(task);
        var context = ArgumentCaptor.forClass(HotspotCollectExecutionContext.class);
        verify(orchestrationService).collectAdminSource(context.capture(), eq("workspace-feed"), any());
        assertThat(context.getValue().operatorUserId()).isEqualTo(9L);
        if (enabled) verify(management).enableAfterValidation(context.getValue());
        else verifyNoInteractions(management);
        verify(jobMapper).finishRunningHotspotJob(eq(201L), anyString(), anyString(), eq(status),
                anyString(), anyString(), anyString());
    }

    private static TbJob task(Long id, String inputJson) {
        TbJob task = new TbJob();
        task.setId(id);
        task.setType("hotspot_global_refresh");
        task.setInputJson(inputJson);
        task.setCancelRequested(false);
        task.setStatus("running");
        task.setWorkerId("test-worker");
        task.setExecutionToken("token-" + id);
        return task;
    }
}
