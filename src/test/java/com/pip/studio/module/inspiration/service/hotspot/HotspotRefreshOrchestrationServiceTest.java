package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.external.hotspot.HotspotFailureEvidencePayload;
import com.pip.studio.module.external.hotspot.HotspotFetchClient;
import com.pip.studio.module.external.hotspot.HotspotFetchEvidenceException;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.service.ops.HotspotRealtimeCacheWriter;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
import com.pip.studio.module.inspiration.support.HotspotTestFixtures;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 热点刷新编排测试。
 */
class HotspotRefreshOrchestrationServiceTest {

    @Test
    void fetchChannelUsesExecutableRequestConfigFromV121WrappedChannelConfig() throws Exception {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey("techcrunch");
        channel.setChannelName("TechCrunch");
        channel.setId(71L);
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setCollectMode("rss");
        channel.setConfigJson("""
                {
                  "schemaVersion": "hotspot-channel-config-v1",
                  "requestConfig": {
                    "feedUrl": "https://techcrunch.com/feed/",
                    "sourceName": "TechCrunch"
                  },
                  "channelOverrides": {
                    "region": "international",
                    "language": "en-US"
                  }
                }
                """);

        HotspotFetchChannelDTO fetchChannel = fetchChannel(channel);

        assertThat(fetchChannel.rawConfigJson()).contains("feedUrl").doesNotContain("requestConfig");
        assertThat(fetchChannel.region()).isEqualTo("international");
        assertThat(fetchChannel.language()).isEqualTo("en-US");
        assertThat(fetchChannel.channelId()).isEqualTo(71L);
        assertThat(fetchChannel.sourceKind()).isEqualTo("rss");
        assertThat(fetchChannel.hotlistEnabled()).isFalse();
        assertThat(fetchChannel.subscriptionEnabled()).isTrue();
        assertThat(fetchChannel.inspirationType()).isEmpty();
        assertThat(fetchChannel.sourceTopN()).isEqualTo(30);
        assertThat(new HotspotSourceFetchService(mock(HotspotFetchClient.class))
                .hasExecutableConfig(fetchChannel)).isTrue();
    }

    @Test
    void hotlistOnlyChannelKeepsItsRankingLimitSeparateFromSubscriptionHistory() throws Exception {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setHotlistEnabled(true);
        channel.setSubscriptionEnabled(false);
        channel.setConfigJson("{}");

        channel.setSubscriptionEnabled(true);

        assertThat(fetchChannel(channel).sourceTopN()).isEqualTo(30);
    }

    @Test
    void collectableChannelRequiresExecutableRequestConfig() throws Exception {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey("baidu-hot");
        channel.setLifecycleStatus("active");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setCollectMode("json");
        channel.setConfigJson("""
                {
                  "schemaVersion": "hotspot-channel-config-v1",
                  "requestConfig": {},
                  "channelOverrides": {
                    "region": "domestic",
                    "language": "zh-CN"
                  }
                }
                """);

        assertThat(isCollectableChannel(channel)).isFalse();
    }

    @Test
    void collectableChannelRequiresExecutableReadyAllowedAndNoManualIntervention() throws Exception {
        TbInspirationChannel channel = executableChannel();

        assertThat(isCollectableChannel(channel)).isTrue();

        channel.setEntryType("parameter_template");
        assertThat(isCollectableChannel(channel)).isFalse();
        channel.setEntryType("executable_channel");

        channel.setConfigStatus("candidate");
        assertThat(isCollectableChannel(channel)).isFalse();
        channel.setConfigStatus("ready");

        channel.setComplianceStatus("review");
        assertThat(isCollectableChannel(channel)).isFalse();
        channel.setComplianceStatus("allowed");

        channel.setManualRequired(true);
        assertThat(isCollectableChannel(channel)).isFalse();
    }

    @Test
    void channelCollectLockFailsClosedWhenRedisClientIsUnavailable() throws Exception {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey("techcrunch");

        HotspotCollectLockService.LockHandle lock = new HotspotCollectLockService(null).acquire(channel, 900);

        assertThat(lock.acquired()).isFalse();
    }

    @Test
    void channelRequestDomainUsesConfiguredEndpointBeforeHomeUrl() throws Exception {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey("api-channel");
        channel.setHomeUrl("https://fallback.example.com/");
        channel.setCollectMode("json");
        channel.setConfigJson("""
                {
                  "requestConfig": {
                    "apiUrl": "https://api.example.com/rank/hot"
                  }
                }
                """);

        assertThat(channelRequestDomain(channel)).isEqualTo("example.com");
    }

    @Test
    void channelDueForRefreshUsesPersistedNextCollectAndManualInterventionState() throws Exception {
        LocalDateTime now = LocalDateTime.of(2026, 7, 10, 8, 0);
        TbInspirationChannel future = new TbInspirationChannel();
        future.setNextCollectTime(now.plusMinutes(1));

        TbInspirationChannel due = new TbInspirationChannel();
        due.setNextCollectTime(now.minusSeconds(1));

        TbInspirationChannel delayedAfterFailure = new TbInspirationChannel();
        delayedAfterFailure.setNextCollectTime(now.plusMinutes(5));

        TbInspirationChannel manualRequired = new TbInspirationChannel();
        manualRequired.setNextCollectTime(now.minusMinutes(10));
        manualRequired.setManualRequired(true);

        assertThat(channelDueForRefresh(future, now)).isFalse();
        assertThat(channelDueForRefresh(due, now)).isTrue();
        assertThat(channelDueForRefresh(delayedAfterFailure, now)).isFalse();
        assertThat(channelDueForRefresh(manualRequired, now)).isFalse();
    }

    @Test
    void workspaceChannelRefreshUsesChannelWorkspaceAndCreator() throws Exception {
        WorkspaceRequestContext schedulerContext = WorkspaceRequestContext.builder()
                .workspaceId(1L)
                .operatorUserId(2L)
                .requestSource("schedule")
                .traceId("scan")
                .build();
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setSourceScope("workspace");
        channel.setWorkspaceId(10L);
        channel.setCreatorUserId(20L);

        WorkspaceRequestContext result = channelRefreshContext(schedulerContext, channel);

        assertThat(result.getWorkspaceId()).isEqualTo(10L);
        assertThat(result.getOperatorUserId()).isEqualTo(20L);
        assertThat(result.getRequestSource()).isEqualTo("schedule");
    }

    @Test
    void channelPlanOrdersLowerPriorityValueFirst() throws Exception {
        if (TableInfoHelper.getTableInfo(TbInspirationChannel.class) == null) {
            TableInfoHelper.initTableInfo(
                    new MapperBuilderAssistant(new Configuration(), ""),
                    TbInspirationChannel.class
            );
        }
        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        when(channelMapper.selectList(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            Wrapper<TbInspirationChannel> wrapper = invocation.getArgument(0);
            assertThat(wrapper.getSqlSegment())
                    .contains("ORDER BY f_priority ASC", "f_sort_weight ASC", "f_channel_key ASC");
            return List.of();
        });
        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod("globalRefreshPlanChannels");
        method.setAccessible(true);

        method.invoke(service);

        verify(channelMapper).selectList(any());
    }

    @Test
    void scheduledPlanUsesSkipLockedClaimAndPreservesClaimOrder() throws Exception {
        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        TbInspirationChannel first = executableChannel();
        first.setId(71L);
        first.setChannelKey("first");
        TbInspirationChannel second = executableChannel();
        second.setId(72L);
        second.setChannelKey("second");
        LocalDateTime now = LocalDateTime.of(2026, 7, 14, 12, 0);
        LocalDateTime reservedUntil = now.plusMinutes(2);
        when(channelMapper.claimDueChannelIds(now, reservedUntil, 100, 35, 25, 30, 10))
                .thenReturn(List.of(72L, 71L));
        when(channelMapper.selectBatchIds(List.of(72L, 71L)))
                .thenReturn(List.of(first, second));
        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod(
                "scheduledRefreshPlanChannels",
                LocalDateTime.class,
                LocalDateTime.class,
                int.class
        );
        method.setAccessible(true);

        @SuppressWarnings("unchecked")
        List<TbInspirationChannel> result = (List<TbInspirationChannel>) method.invoke(
                service,
                now,
                reservedUntil,
                100
        );

        assertThat(result).extracting(TbInspirationChannel::getChannelKey)
                .containsExactly("second", "first");
        String mapperXml = Files.readString(Path.of(
                "src/main/resources/mapper/TbInspirationChannelMapper.xml"
        ));
        assertThat(mapperXml)
                .contains("FOR UPDATE OF channel SKIP LOCKED")
                .contains("NOT EXISTS")
                .contains("f_next_collect_time = #{reservedUntil}");
    }

    @Test
    void dueSchedulerBatchesJobsByWorkspaceOperatorAndTriggerType() {
        TbInspirationChannel first = executableChannel();
        first.setId(71L);
        first.setChannelKey("system-first");
        first.setSourceScope("system");
        TbInspirationChannel second = executableChannel();
        second.setId(72L);
        second.setChannelKey("system-second");
        second.setSourceScope("system");
        TbInspirationChannel retry = executableChannel();
        retry.setId(73L);
        retry.setChannelKey("workspace-retry");
        retry.setSourceScope("workspace");
        retry.setWorkspaceId(91L);
        retry.setCreatorUserId(92L);
        retry.setLastCollectRecordId(81L);

        TbInspirationCollectRecord failedRecord = new TbInspirationCollectRecord();
        failedRecord.setId(81L);
        failedRecord.setStatus("failed");

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        TbInspirationCollectRecordMapper collectRecordMapper = mock(TbInspirationCollectRecordMapper.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        CommandService commandService = mock(CommandService.class);
        JobService jobService = mock(JobService.class);
        HotspotRealtimeCacheWriter cacheWriter = mock(HotspotRealtimeCacheWriter.class);
        when(channelMapper.claimDueChannelIds(
                any(LocalDateTime.class),
                any(LocalDateTime.class),
                anyInt(),
                anyInt(),
                anyInt(),
                anyInt(),
                anyInt()
        ))
                .thenReturn(List.of(71L, 72L, 73L));
        when(channelMapper.selectBatchIds(List.of(71L, 72L, 73L)))
                .thenReturn(List.of(first, second, retry));
        when(collectRecordMapper.selectBatchIds(List.of(81L))).thenReturn(List.of(failedRecord));
        when(fetchService.hasExecutableConfig(any(HotspotFetchChannelDTO.class))).thenReturn(true);

        AtomicLong commandIds = new AtomicLong(100L);
        when(commandService.createCommandRef(any(WorkspaceRequestContext.class), any()))
                .thenAnswer(invocation -> commandRef(
                        commandIds.incrementAndGet(),
                        invocation.getArgument(0)
                ));
        List<List<JobCreateForm>> createdBatches = new java.util.ArrayList<>();
        AtomicLong jobIds = new AtomicLong(200L);
        when(jobService.createJobRefsBatch(any(WorkspaceRequestContext.class), anyList()))
                .thenAnswer(invocation -> {
                    WorkspaceRequestContext context = invocation.getArgument(0);
                    List<JobCreateForm> forms = invocation.getArgument(1);
                    createdBatches.add(List.copyOf(forms));
                    return forms.stream()
                            .map(form -> jobRef(jobIds.incrementAndGet(), context, form))
                            .toList();
                });

        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                collectRecordMapper,
                fetchService,
                null,
                commandService,
                jobService,
                null,
                cacheWriter,
                null,
                null,
                null,
                null
        );
        HotspotRefreshVO result = service.submitDueSourceRefreshJobs(
                WorkspaceRequestContext.builder()
                        .workspaceId(1L)
                        .operatorUserId(2L)
                        .requestSource("schedule")
                        .traceId("scheduled-source-scanner:100")
                        .build()
        );

        assertThat(result.getRefreshedCount()).isEqualTo(3);
        assertThat(result.getFailedCount()).isZero();
        assertThat(result.getCooldownCount()).isZero();
        assertThat(createdBatches).extracting(List::size).containsExactlyInAnyOrder(2, 1);
        assertThat(createdBatches.stream()
                .flatMap(List::stream)
                .filter(form -> form.getWorkspaceId().equals(91L))
                .map(JobCreateForm::getInputJson))
                .singleElement()
                .asString()
                .contains("\"source\":\"retry\"");
        verify(commandService, times(2)).createCommandRef(any(WorkspaceRequestContext.class), any());
        verify(jobService, times(2)).createJobRefsBatch(any(WorkspaceRequestContext.class), anyList());
        verify(channelMapper, never()).releaseDueChannelClaim(anyLong(), any(), any());
    }

    @Test
    void dueSchedulerReleasesOnlyChannelsWithoutCreatedJob() {
        TbInspirationChannel submitted = executableChannel();
        submitted.setId(71L);
        submitted.setChannelKey("submitted");
        submitted.setSourceScope("system");
        TbInspirationChannel conflicted = executableChannel();
        conflicted.setId(72L);
        conflicted.setChannelKey("conflicted");
        conflicted.setSourceScope("system");

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        CommandService commandService = mock(CommandService.class);
        JobService jobService = mock(JobService.class);
        HotspotRealtimeCacheWriter cacheWriter = mock(HotspotRealtimeCacheWriter.class);
        when(channelMapper.claimDueChannelIds(
                any(LocalDateTime.class),
                any(LocalDateTime.class),
                anyInt(),
                anyInt(),
                anyInt(),
                anyInt(),
                anyInt()
        ))
                .thenReturn(List.of(71L, 72L));
        when(channelMapper.selectBatchIds(List.of(71L, 72L)))
                .thenReturn(List.of(submitted, conflicted));
        when(fetchService.hasExecutableConfig(any(HotspotFetchChannelDTO.class))).thenReturn(true);
        when(cacheWriter.channelRefreshIssue(any(), any(), any())).thenReturn(Map.of());
        when(commandService.createCommandRef(any(WorkspaceRequestContext.class), any()))
                .thenAnswer(invocation -> commandRef(101L, invocation.getArgument(0)));
        when(jobService.createJobRefsBatch(any(WorkspaceRequestContext.class), anyList()))
                .thenAnswer(invocation -> {
                    WorkspaceRequestContext context = invocation.getArgument(0);
                    List<JobCreateForm> forms = invocation.getArgument(1);
                    return List.of(jobRef(201L, context, forms.getFirst()));
                });

        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                fetchService,
                null,
                commandService,
                jobService,
                null,
                cacheWriter,
                null,
                null,
                null,
                null
        );
        HotspotRefreshVO result = service.submitDueSourceRefreshJobs(
                WorkspaceRequestContext.builder()
                        .workspaceId(1L)
                        .operatorUserId(2L)
                        .requestSource("schedule")
                        .traceId("scheduled-source-scanner:100")
                        .build()
        );

        assertThat(result.getRefreshedCount()).isEqualTo(1);
        assertThat(result.getCooldownCount()).isEqualTo(1);
        verify(channelMapper, never()).releaseDueChannelClaim(eq(71L), any(), any());
        verify(channelMapper).releaseDueChannelClaim(eq(72L), any(LocalDateTime.class), any(LocalDateTime.class));
    }

    @Test
    void refreshJobAllowsLeaseRecoveryRetries() throws Exception {
        HotspotRefreshOrchestrationService service = service();
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod(
                "refreshJobForm",
                WorkspaceRequestContext.class,
                com.pip.studio.module.execution.model.dto.CommandRefDTO.class,
                int.class,
                int.class,
                TbInspirationChannel.class
        );
        method.setAccessible(true);
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey("openai-news");

        JobCreateForm form = (JobCreateForm) method.invoke(
                service,
                WorkspaceRequestContext.builder()
                        .workspaceId(10L)
                        .operatorUserId(20L)
                        .requestSource("schedule")
                        .traceId("scheduled-channel-bucket:1")
                        .build(),
                null,
                1,
                0,
                channel
        );

        assertThat(form.getMaxAttempts()).isEqualTo(3);
    }

    @Test
    void failedLastCollectRecordMakesNextScheduledRunARetry() throws Exception {
        TbInspirationCollectRecordMapper collectRecordMapper = mock(TbInspirationCollectRecordMapper.class);
        TbInspirationCollectRecord failedRecord = new TbInspirationCollectRecord();
        failedRecord.setId(81L);
        failedRecord.setStatus("failed");
        when(collectRecordMapper.selectBatchIds(List.of(81L))).thenReturn(List.of(failedRecord));
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(71L);
        channel.setLastCollectRecordId(81L);
        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                null,
                collectRecordMapper,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod(
                "scheduledTriggerTypes",
                List.class
        );
        method.setAccessible(true);

        @SuppressWarnings("unchecked")
        Map<Long, String> result = (Map<Long, String>) method.invoke(service, List.of(channel));
        assertThat(result).containsEntry(71L, HotspotCollectTriggerTypeEnum.RETRY.getValue());
    }

    @Test
    void adminRecoveryKeepsManualInterventionWhileStandardRetryJobIsQueued() {
        TbInspirationChannel channel = executableChannel();
        channel.setId(71L);
        channel.setChannelKey("recovery-channel");
        channel.setChannelName("Recovery Channel");
        channel.setLifecycleStatus("restricted");
        channel.setManualRequired(true);
        channel.setManualRequiredReason("连续失败等待人工恢复");
        channel.setManualRequiredTime(LocalDateTime.of(2026, 7, 15, 5, 0));

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        CommandService commandService = mock(CommandService.class);
        JobService jobService = mock(JobService.class);
        HotspotRateLimitService rateLimitService = mock(HotspotRateLimitService.class);
        when(channelMapper.selectOne(any())).thenReturn(channel);
        when(fetchService.hasExecutableConfig(any(HotspotFetchChannelDTO.class))).thenReturn(true);
        when(jobService.hasActiveHotspotChannelJob("recovery-channel")).thenReturn(false);
        when(channelMapper.selectById(channel.getId())).thenReturn(channel);
        when(channelMapper.updateById(any(TbInspirationChannel.class))).thenReturn(1);
        when(rateLimitService.acquireChannelRefresh(100L, "recovery-channel"))
                .thenReturn(HotspotRateLimitService.RateLimitResult.passed());
        when(commandService.createCommandRef(any(WorkspaceRequestContext.class), any()))
                .thenAnswer(invocation -> commandRef(101L, invocation.getArgument(0)));
        when(jobService.createJobRef(any(WorkspaceRequestContext.class), any()))
                .thenAnswer(invocation -> jobRef(
                        201L,
                        invocation.getArgument(0),
                        invocation.getArgument(1)
                ));
        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                fetchService,
                null,
                commandService,
                jobService,
                null,
                null,
                rateLimitService,
                null,
                null,
                null
        );

        HotspotRefreshVO result = service.submitAdminSourceRecoveryJob(
                WorkspaceRequestContext.builder()
                        .workspaceId(100L)
                        .operatorUserId(200L)
                        .requestSource("admin")
                        .traceId("admin-recovery")
                        .build(),
                "recovery-channel"
        );

        assertThat(result.getJobId()).isEqualTo(201L);
        assertThat(result.getJobStatus()).isEqualTo("queued");
        assertThat(channel.getLifecycleStatus()).isEqualTo("restricted");
        assertThat(channel.getManualRequired()).isTrue();
        assertThat(channel.getRecoveryStatus()).isEqualTo("pending_it");
        assertThat(channel.getRecoveryRepairJobId()).isEqualTo(201L);
        assertThat(channel.getManualRequiredTime()).isNotNull();
        verify(channelMapper).updateById(any(TbInspirationChannel.class));
        verify(jobService, times(2)).lockHotspotChannelJobCreation("recovery-channel");
        assertThatThrownBy(() -> service.submitAdminSourceRecoveryJob(
                WorkspaceRequestContext.builder().workspaceId(100L).operatorUserId(200L).build(),
                71L, "another-key")).isInstanceOf(BusinessException.class).hasMessageContaining("IT");
        verify(commandService).createCommandRef(
                any(WorkspaceRequestContext.class),
                any()
        );
        verify(jobService).createJobRef(
                any(WorkspaceRequestContext.class),
                any()
        );
    }

    @Test
    void recoveryDoesNotClearRestrictionWhenCollectedChannelWasChangedDuringFetch() {
        TbInspirationChannel channel = executableChannel();
        channel.setId(71L);
        channel.setChannelKey("recovery-channel");
        channel.setLifecycleStatus("restricted");
        channel.setManualRequired(true);
        channel.setConfigHash("current-config");
        channel.setSourceUrl("https://example.com/current.xml");
        channel.setRecoveryRepairJobId(1L);
        channel.setRecoveryRepairConfigHash(HotspotChannelRecoveryPolicy.configFingerprint(channel));
        TbInspirationChannel changed = executableChannel();
        changed.setId(71L);
        changed.setChannelKey("recovery-channel");
        changed.setLifecycleStatus("restricted");
        changed.setManualRequired(true);
        changed.setConfigHash("new-config");
        changed.setSourceUrl("https://example.com/new.xml");

        var channelMapper = mock(TbInspirationChannelMapper.class);
        var sourceFetchService = mock(HotspotSourceFetchService.class);
        var executor = mock(HotspotChannelCollectionExecutor.class);
        var service = new HotspotRefreshOrchestrationService(
                channelMapper, null, sourceFetchService, null, null, mock(JobService.class), null, null, null, null, null, null
        );
        service.setChannelCollectionExecutor(executor);
        when(sourceFetchService.hasExecutableConfig(any())).thenReturn(true);
        when(channelMapper.selectById(71L)).thenReturn(channel, changed);
        when(executor.execute(any(), any(), any())).thenReturn(
                HotspotRefreshVO.builder().ok(true).refreshedCount(1).build());

        var result = service.recoverSource(
                new HotspotCollectExecutionContext(1L, "token", 100L, 200L, "retry", 71L),
                "recovery-channel",
                () -> false
        );

        assertThat(result.getOk()).isFalse();
        assertThat(result.getMessage()).contains("未恢复");
        verify(channelMapper, times(2)).selectById(71L);
    }

    @Test
    void webSubRefreshKeepsActiveJobDedupButBypassesManualSubmissionCooldown() {
        TbInspirationChannel channel = executableChannel();
        channel.setId(71L);
        channel.setChannelKey("websub-channel");
        channel.setChannelName("WebSub Channel");
        channel.setSourceScope("system");

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        CommandService commandService = mock(CommandService.class);
        JobService jobService = mock(JobService.class);
        HotspotRateLimitService rateLimitService = mock(HotspotRateLimitService.class);
        AtomicReference<WorkspaceRequestContext> submittedContext = new AtomicReference<>();
        when(channelMapper.selectOne(any())).thenReturn(channel);
        when(fetchService.hasExecutableConfig(any(HotspotFetchChannelDTO.class))).thenReturn(true);
        when(jobService.hasActiveHotspotChannelJob("websub-channel")).thenReturn(false);
        when(commandService.createCommandRef(any(WorkspaceRequestContext.class), any()))
                .thenAnswer(invocation -> {
                    submittedContext.set(invocation.getArgument(0));
                    return commandRef(101L, invocation.getArgument(0));
                });
        when(jobService.createJobRef(any(WorkspaceRequestContext.class), any()))
                .thenAnswer(invocation -> jobRef(
                        201L,
                        invocation.getArgument(0),
                        invocation.getArgument(1)
                ));
        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                fetchService,
                null,
                commandService,
                jobService,
                null,
                null,
                rateLimitService,
                null,
                null,
                null
        );

        HotspotRefreshVO result = service.submitWebSubSourceRefreshJob(
                "websub-channel",
                "payload-digest"
        );

        assertThat(result.getJobId()).isEqualTo(201L);
        assertThat(submittedContext.get().getRequestSource())
                .isEqualTo(HotspotCollectTriggerTypeEnum.WEB_SUB.getValue());
        assertThat(submittedContext.get().getTraceId()).isEqualTo("websub:payload-digest");
        verify(jobService).lockHotspotChannelJobCreation("websub-channel");
        verify(rateLimitService, never()).acquireChannelRefresh(anyLong(), anyString());
    }

    @Test
    void fetchAndPersistenceStagesUseDedicatedExecutors() throws Exception {
        AtomicInteger fetchExecutions = new AtomicInteger();
        AtomicInteger persistenceExecutions = new AtomicInteger();
        HotspotCollectStageExecutor executor = new HotspotCollectStageExecutor();
        executor.setHotspotFetchExecutor(command -> {
            fetchExecutions.incrementAndGet();
            command.run();
        });
        executor.setHotspotPersistenceExecutor(command -> {
            persistenceExecutions.incrementAndGet();
            command.run();
        });

        assertThat(executor.executeFetch(() -> "fetch")).isEqualTo("fetch");
        assertThat(executor.executePersistence(() -> "persist")).isEqualTo("persist");
        assertThat(fetchExecutions).hasValue(1);
        assertThat(persistenceExecutions).hasValue(1);
    }

    @Test
    void stalledExecutorStageFailsAtHardTimeout() throws Exception {
        HotspotCollectStageExecutor executor = new HotspotCollectStageExecutor();
        org.springframework.core.task.TaskExecutor stalledExecutor = command -> {
            // 模拟任务已经进入执行器但 Worker 永久不再运行该命令。
        };

        assertThatThrownBy(() -> executor.executeOn(stalledExecutor, () -> "never", 1, "测试"))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("执行超时");
    }

    @Test
    void fetchStageTimeoutMarksStartedCollectRecordFailed() throws Exception {
        TbInspirationChannel channel = executableChannel();
        channel.setId(71L);
        channel.setChannelName("Example Feed");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);

        TbInspirationCollectRecord run = new TbInspirationCollectRecord();
        run.setId(81L);

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotPersistenceService persistenceService = mock(HotspotPersistenceService.class);
        HotspotRealtimeCacheWriter cacheWriter = mock(HotspotRealtimeCacheWriter.class);
        HotspotChannelConfigGuard configGuard = mock(HotspotChannelConfigGuard.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<RedissonClient> redissonProvider = mock(ObjectProvider.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);

        when(channelMapper.selectOne(any())).thenReturn(channel);
        when(persistenceService.startRun(eq(channel), any(HotspotCollectExecutionContext.class))).thenReturn(run);
        when(cacheWriter.channelRefreshIssue(any(), any(), any())).thenReturn(Map.of());
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), eq(java.util.concurrent.TimeUnit.SECONDS))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(fetchService.hasExecutableConfig(any(HotspotFetchChannelDTO.class))).thenReturn(true);
        when(fetchService.fetchResult(any(HotspotFetchChannelDTO.class), anyInt()))
                .thenThrow(new BusinessException(
                        Code.HOTSPOT_REFRESH_FAILED,
                        "热点采集外部抓取阶段执行超时"
                ));

        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                fetchService,
                persistenceService,
                null,
                null,
                redissonProvider,
                cacheWriter,
                null,
                configGuard,
                null,
                null
        );
        var result = service.refreshSource(
                new HotspotCollectExecutionContext(100L, 200L, 300L, "schedule"),
                channel.getChannelKey()
        );

        assertThat(result.getFailedCount()).isEqualTo(1);
        verify(persistenceService).markRunFailed(
                eq(run),
                eq(String.valueOf(Code.HOTSPOT_REFRESH_FAILED.getCode())),
                contains("执行超时")
        );
    }

    @Test
    void fetchEvidenceFailurePersistsOnlyEncryptedEvidenceMetadata() throws Exception {
        TbInspirationChannel channel = executableChannel();
        channel.setId(71L);
        channel.setChannelName("Evidence Feed");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);

        TbInspirationCollectRecord run = new TbInspirationCollectRecord();
        run.setId(81L);

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotPersistenceService persistenceService = mock(HotspotPersistenceService.class);
        HotspotRealtimeCacheWriter cacheWriter = mock(HotspotRealtimeCacheWriter.class);
        HotspotChannelConfigGuard configGuard = mock(HotspotChannelConfigGuard.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        HotspotFailureEvidenceService evidenceService = mock(HotspotFailureEvidenceService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<RedissonClient> redissonProvider = mock(ObjectProvider.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        byte[] responseBytes = "{\"token\":\"private-token\",\"error\":\"invalid payload\"}"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8);
        HotspotFetchEvidenceException fetchFailure = new HotspotFetchEvidenceException(
                new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED, "热点来源响应解析失败"),
                new HotspotFailureEvidencePayload(responseBytes, "application/json")
        );
        HotspotFailureEvidenceService.EvidenceMetadata metadata =
                new HotspotFailureEvidenceService.EvidenceMetadata(
                        "pipfile/100/hotspot/failure-evidence/2026/07/15/evidence.evidence",
                        "payload-hash",
                        48L,
                        "application/json",
                        "2026-07-16T00:00:00Z"
                );

        when(channelMapper.selectOne(any())).thenReturn(channel);
        when(persistenceService.startRun(eq(channel), any(HotspotCollectExecutionContext.class))).thenReturn(run);
        when(cacheWriter.channelRefreshIssue(any(), any(), any())).thenReturn(Map.of());
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), eq(java.util.concurrent.TimeUnit.SECONDS))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(fetchService.hasExecutableConfig(any(HotspotFetchChannelDTO.class))).thenReturn(true);
        when(fetchService.fetchResult(any(HotspotFetchChannelDTO.class), anyInt())).thenThrow(fetchFailure);
        when(evidenceService.capture(eq(channel), any(byte[].class), eq("application/json")))
                .thenReturn(metadata);

        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                fetchService,
                persistenceService,
                null,
                null,
                redissonProvider,
                cacheWriter,
                null,
                configGuard,
                null,
                null
        );
        service.setFailureEvidenceService(evidenceService);

        var result = service.refreshSource(
                new HotspotCollectExecutionContext(100L, 200L, 300L, "schedule"),
                channel.getChannelKey()
        );

        assertThat(result.getFailedCount()).isEqualTo(1);
        verify(evidenceService).capture(eq(channel), any(byte[].class), eq("application/json"));
        verify(persistenceService).markRunFailed(
                eq(run),
                eq(String.valueOf(Code.HOTSPOT_SOURCE_PARSE_FAILED.getCode())),
                contains("解析失败"),
                eq(0),
                contains("\"storageKey\":\"pipfile/100/hotspot/failure-evidence")
        );
    }

    @Test
    void cacheFailureAfterSuccessfulPersistenceDoesNotFailCollection() throws Exception {
        TbInspirationChannel channel = executableChannel();
        channel.setId(71L);
        channel.setChannelName("Apple");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);

        TbInspirationCollectRecord run = new TbInspirationCollectRecord();
        run.setId(81L);
        HotspotFetchedItem row = HotspotTestFixtures.sourceItem(
                "Apple 发布新视频",
                "Apple",
                "https://www.youtube.com/watch?v=example",
                "https://i.ytimg.com/vi/example/hqdefault.jpg",
                0D,
                "",
                "2026-07-29T02:00:00Z",
                false,
                "youtube:video:example",
                0,
                "",
                "{}",
                "Apple",
                "",
                "digest"
        );
        List<HotspotFetchedItem> rows = List.of(row);
        HotspotFetchResult fetchResult = new HotspotFetchResult(
                channel.getChannelKey(),
                channel.getChannelName(),
                "2026-07-29T02:05:32Z",
                rows,
                false,
                false,
                "",
                "",
                "",
                "digest"
        );

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotPersistenceService persistenceService = mock(HotspotPersistenceService.class);
        HotspotRealtimeCacheWriter cacheWriter = mock(HotspotRealtimeCacheWriter.class);
        HotspotChannelConfigGuard configGuard = mock(HotspotChannelConfigGuard.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<RedissonClient> redissonProvider = mock(ObjectProvider.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);

        when(channelMapper.selectOne(any())).thenReturn(channel);
        when(persistenceService.startRun(eq(channel), any(HotspotCollectExecutionContext.class))).thenReturn(run);
        when(persistenceService.persistFetchedItems(eq(channel), eq(run), eq(rows), eq(false)))
                .thenReturn(HotspotPersistenceService.PersistResult.empty());
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), eq(java.util.concurrent.TimeUnit.SECONDS))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(fetchService.hasExecutableConfig(any(HotspotFetchChannelDTO.class))).thenReturn(true);
        when(fetchService.fetchResult(any(HotspotFetchChannelDTO.class), anyInt())).thenReturn(fetchResult);
        when(cacheWriter.writeChannelLatestCache(channel, rows))
                .thenThrow(new IllegalStateException("cache write failed"));

        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                fetchService,
                persistenceService,
                null,
                null,
                redissonProvider,
                cacheWriter,
                null,
                configGuard,
                null,
                null
        );

        HotspotRefreshVO result = service.refreshSource(
                new HotspotCollectExecutionContext(100L, 200L, 300L, "retry"),
                channel.getChannelKey()
        );

        assertThat(result.getFailedCount()).isZero();
        verify(persistenceService).markRunSuccess(
                run,
                HotspotPersistenceService.PersistResult.empty(),
                false,
                fetchResult
        );
        verify(persistenceService, never()).markRunFailed(any(), anyString(), anyString());
    }

    @Test
    void notModifiedFeedCompletesRunWithoutPersistingFactsOrObservations() throws Exception {
        TbInspirationChannel channel = executableChannel();
        channel.setId(71L);
        channel.setChannelName("Conditional Feed");
        channel.setSourceKind("rss");
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);

        TbInspirationCollectRecord run = new TbInspirationCollectRecord();
        run.setId(81L);

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotPersistenceService persistenceService = mock(HotspotPersistenceService.class);
        HotspotRealtimeCacheWriter cacheWriter = mock(HotspotRealtimeCacheWriter.class);
        HotspotChannelConfigGuard configGuard = mock(HotspotChannelConfigGuard.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<RedissonClient> redissonProvider = mock(ObjectProvider.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock lock = mock(RLock.class);
        HotspotFetchResult notModified = new HotspotFetchResult(
                channel.getChannelKey(),
                channel.getChannelName(),
                channel.getId(),
                channel.getSourceKind(),
                channel.getHotlistEnabled(),
                channel.getSubscriptionEnabled(),
                "",
                "2026-07-14T01:00:00Z",
                List.of(),
                "java-adapter-v2",
                "hotspot-source-profile-v2",
                "",
                "{}",
                "{}",
                false,
                false,
                "",
                "",
                "",
                "",
                "{\"outputCheckpoint\":{\"etag\":\"feed-v2\"}}",
                true,
                304,
                0L,
                12L,
                null
        );

        when(channelMapper.selectOne(any())).thenReturn(channel);
        when(persistenceService.startRun(eq(channel), any(HotspotCollectExecutionContext.class))).thenReturn(run);
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(anyLong(), anyLong(), eq(java.util.concurrent.TimeUnit.SECONDS))).thenReturn(true);
        when(lock.isHeldByCurrentThread()).thenReturn(true);
        when(fetchService.hasExecutableConfig(any(HotspotFetchChannelDTO.class))).thenReturn(true);
        when(fetchService.fetchResult(any(HotspotFetchChannelDTO.class), anyInt())).thenReturn(notModified);

        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                fetchService,
                persistenceService,
                null,
                null,
                redissonProvider,
                cacheWriter,
                null,
                configGuard,
                null,
                null
        );

        var result = service.refreshSource(
                new HotspotCollectExecutionContext(100L, 200L, 300L, "schedule"),
                channel.getChannelKey()
        );

        assertThat(result.getFailedCount()).isZero();
        assertThat(result.getTrendPointCount()).isZero();
        verify(persistenceService, never()).persistFetchedItems(
                any(),
                any(TbInspirationCollectRecord.class),
                any(),
                anyBoolean()
        );
        verify(persistenceService).markRunSuccess(
                eq(run),
                eq(HotspotPersistenceService.PersistResult.empty()),
                eq(false),
                eq(notModified)
        );
        verify(cacheWriter, never()).writeChannelLatestCache(any(), any());
    }

    @Test
    void skippedChannelKeepsJobExecutionContextAndManualTrigger() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey("baidu-hot");
        channel.setChannelName("百度热搜");
        channel.setLifecycleStatus("active");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setCollectMode("json");
        channel.setConfigJson("""
                {
                  "schemaVersion": "hotspot-channel-config-v1",
                  "requestConfig": {}
                }
                """);
        TbInspirationCollectRecord record = new TbInspirationCollectRecord();
        record.setId(1L);
        HotspotCollectExecutionContext context = new HotspotCollectExecutionContext(100L, 200L, 300L, "manual");

        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotPersistenceService persistenceService = mock(HotspotPersistenceService.class);
        HotspotRealtimeCacheWriter cacheWriter = mock(HotspotRealtimeCacheWriter.class);
        when(channelMapper.selectOne(any())).thenReturn(channel);
        when(persistenceService.startRun(channel, context)).thenReturn(record);
        when(cacheWriter.channelRefreshIssue(any(), any(), any())).thenReturn(Map.of());

        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                sourceFetchService(),
                persistenceService,
                null,
                null,
                null,
                cacheWriter,
                null,
                null,
                null,
                null
        );

        service.refreshSource(context, "baidu-hot");

        verify(persistenceService).startRun(channel, context);
        verify(persistenceService).markRunSkipped(
                record,
                String.valueOf(Code.HOTSPOT_SOURCE_RESTRICTED.getCode()),
                "渠道缺少可执行采集配置"
        );
    }

    private HotspotFetchChannelDTO fetchChannel(TbInspirationChannel channel) throws Exception {
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod("fetchChannel", TbInspirationChannel.class);
        method.setAccessible(true);
        return (HotspotFetchChannelDTO) method.invoke(service(), channel);
    }

    private boolean isCollectableChannel(TbInspirationChannel channel) throws Exception {
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod("isCollectableChannel", TbInspirationChannel.class);
        method.setAccessible(true);
        return (Boolean) method.invoke(service(), channel);
    }

    @Test
    void registeredAdapterIsCollectableOnlyWithExecutableConfiguration() throws Exception {
        HotspotBuiltinAdapterService builtinAdapterService =
                new HotspotBuiltinAdapterService(sourceFetchService());
        HotspotRefreshOrchestrationService service = service(builtinAdapterService, null);
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod("isCollectableChannel", TbInspirationChannel.class);
        method.setAccessible(true);

        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setLifecycleStatus("active");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setCollectMode("adapter");
        channel.setAdapterCode("kuaishou_hot");
        channel.setConfigJson("""
                {
                  "schemaVersion": "hotspot-channel-config-v1",
                  "requestConfig": {
                    "apiUrl": "https://www.kuaishou.com/?isHome=1"
                  }
                }
                """);

        assertThat((Boolean) method.invoke(service, channel)).isTrue();

        channel.setConfigJson("""
                {
                  "schemaVersion": "hotspot-channel-config-v1",
                  "requestConfig": {}
                }
                """);
        assertThat((Boolean) method.invoke(service, channel)).isFalse();
    }

    @Test
    void onFollowChannelWithoutActiveWorkspaceIsNotCollectable() throws Exception {
        TbInspirationUserFollowMapper followMapper = mock(TbInspirationUserFollowMapper.class);
        when(followMapper.countActiveSubscriptionWorkspaces(71L)).thenReturn(0L);

        assertThat(isCollectableChannel(onFollowSubscriptionChannel(), followMapper)).isFalse();
    }

    @Test
    void onFollowChannelWithActiveWorkspaceIsCollectable() throws Exception {
        TbInspirationUserFollowMapper followMapper = mock(TbInspirationUserFollowMapper.class);
        when(followMapper.countActiveSubscriptionWorkspaces(71L)).thenReturn(1L);

        assertThat(isCollectableChannel(onFollowSubscriptionChannel(), followMapper)).isTrue();
    }

    @Test
    void manualOnFollowCollectionWithoutSubscribersIsAcceptedAndExecutedButNotScheduled() {
        TbInspirationChannel channel = onFollowSubscriptionChannel();
        var channels = mock(TbInspirationChannelMapper.class);
        var follows = mock(TbInspirationUserFollowMapper.class);
        var fetch = mock(HotspotSourceFetchService.class);
        var commands = mock(CommandService.class);
        var jobs = mock(JobService.class);
        var executor = mock(HotspotChannelCollectionExecutor.class);
        var rateLimit = mock(HotspotRateLimitService.class);
        var plan = new HotspotCollectPlanService(channels, null, fetch, null, follows);
        when(channels.selectById(channel.getId())).thenReturn(channel);
        when(fetch.hasExecutableConfig(any())).thenReturn(true);
        when(follows.countActiveSubscriptionWorkspaces(channel.getId())).thenReturn(0L);
        when(commands.createCommandRef(any(), any())).thenAnswer(invocation -> commandRef(101L, invocation.getArgument(0)));
        when(jobs.createJobRef(any(), any())).thenAnswer(invocation ->
                jobRef(201L, invocation.getArgument(0), invocation.getArgument(1)));
        var service = new HotspotRefreshOrchestrationService(channels, null, fetch, null, commands,
                jobs, null, null, rateLimit, null, null, null);
        service.setCollectPlanService(plan);
        service.setChannelCollectionExecutor(executor);
        var context = WorkspaceRequestContext.builder().workspaceId(100L).operatorUserId(200L)
                .requestSource("admin.inspiration.news.channel.collect").build();

        HotspotRefreshVO accepted = service.submitAdminSourceCollectJob(context, channel.getId(), "manual-zero-follow");
        assertThat(accepted.getJobId()).isEqualTo(201L);
        assertThat(plan.isScheduledCollectableChannel(channel)).isFalse();
        var execution = new HotspotCollectExecutionContext(201L, "lease", 100L, 200L, "manual", channel.getId());
        service.refreshSource(execution, channel.getChannelKey());
        verify(executor).execute(eq(channel), eq(execution), any());

        for (String status : List.of("paused", "disabled", "restricted")) {
            channel.setLifecycleStatus(status);
            channel.setSourceScope("workspace");
            channel.setWorkspaceId(999L);
            channel.setComplianceStatus("blocked");
            channel.setManualRequired(true);
            assertThat(service.submitAdminSourceCollectJob(context, channel.getId(), status).getOk()).isTrue();
            assertThat(service.submitAdminSourceValidationJob(context, channel.getId(), status).getOk()).isTrue();
            assertThat(service.submitAdminSourceEnableJob(context, channel.getId(), status).getOk()).isTrue();
            service.collectAdminSource(execution, channel.getChannelKey(), () -> false);
            assertThat(plan.isCollectableChannel(channel, true)).isFalse();
            assertThat(channel.getLifecycleStatus()).isEqualTo(status);
            assertThat(channel.getWorkspaceId()).isEqualTo(999L);
        }
        verify(rateLimit, never()).acquireChannelRefresh(any(), any());
        var submitted = org.mockito.ArgumentCaptor.forClass(JobCreateForm.class);
        verify(jobs, times(10)).createJobRef(any(), submitted.capture());
        assertThat(submitted.getValue().getInputJson()).contains("validateAndEnableHotspotChannel", "enable_fingerprint");
        channel.setEntryType("route_template");
        assertThatThrownBy(() -> service.submitAdminSourceCollectJob(context, channel.getId(), "template"))
                .hasMessageContaining("参数模板");
        channel.setEntryType("executable_channel");
        org.mockito.Mockito.doThrow(new BusinessException(Code.INSP_ADMIN_FORBIDDEN))
                .when(jobs).requireSystemTaskOperator(100L, 200L);
        assertThatThrownBy(() -> service.submitAdminSourceCollectJob(context, channel.getId(), "forged"))
                .isInstanceOf(BusinessException.class);
        assertThatThrownBy(() -> service.collectAdminSource(execution, channel.getChannelKey(), () -> false))
                .isInstanceOf(BusinessException.class);
        channel.setLifecycleStatus("active");
        channel.setComplianceStatus("blocked");
        assertThat(plan.isCollectableChannel(channel, true)).isFalse();
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(true);
        assertThat(plan.isCollectableChannel(channel, true)).isFalse();
    }

    @Test
    void onlyAuthorizedAdminValidationBypassesGovernanceWithoutWritingFacts() {
        TbInspirationChannel channel = executableChannel();
        channel.setComplianceStatus("blocked");
        channel.setLifecycleStatus("disabled");
        var fetch = mock(HotspotChannelFetchService.class);
        var stages = new HotspotCollectStageExecutor();
        var validation = new HotspotChannelValidationService(mock(HotspotChannelConfigGuard.class),
                fetch, stages, java.time.Clock.systemUTC());
        assertThat(validation.validate(channel, () -> false).blockedStage()).isEqualTo("compliance_blocked");
        verify(fetch, never()).fetch(any());
        validation.validate(channel, () -> false, true);
        verify(fetch).fetch(channel);
        assertThat(channel.getLifecycleStatus()).isEqualTo("disabled");
        assertThat(channel.getComplianceStatus()).isEqualTo("blocked");
    }

    private String channelRequestDomain(TbInspirationChannel channel) throws Exception {
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod("channelRequestDomain", TbInspirationChannel.class);
        method.setAccessible(true);
        return (String) method.invoke(service(), channel);
    }

    private boolean channelDueForRefresh(TbInspirationChannel channel, LocalDateTime now) throws Exception {
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod("channelDueForRefresh", TbInspirationChannel.class, LocalDateTime.class);
        method.setAccessible(true);
        return (Boolean) method.invoke(service(), channel, now);
    }

    private WorkspaceRequestContext channelRefreshContext(
            WorkspaceRequestContext context,
            TbInspirationChannel channel
    ) throws Exception {
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod(
                "channelRefreshContext",
                WorkspaceRequestContext.class,
                TbInspirationChannel.class
        );
        method.setAccessible(true);
        return (WorkspaceRequestContext) method.invoke(service(), context, channel);
    }

    private CommandRefDTO commandRef(Long commandId, WorkspaceRequestContext context) {
        return new CommandRefDTO(
                commandId,
                context.getWorkspaceId(),
                context.getOperatorUserId(),
                null,
                "inspiration.collect_hotspots",
                context.getRequestSource(),
                "command-" + commandId,
                "approved",
                false,
                "normal",
                null,
                "{}",
                null,
                "{}",
                0L,
                "{}",
                "",
                "",
                context.getTraceId(),
                null,
                null,
                "{}"
        );
    }

    private JobRefDTO jobRef(
            Long jobId,
            WorkspaceRequestContext context,
            JobCreateForm form
    ) {
        return new JobRefDTO(
                jobId,
                context.getWorkspaceId(),
                form.getCommandId(),
                form.getParentJobId(),
                form.getJobKey(),
                context.getTraceId(),
                context.getOperatorUserId(),
                form.getAccountId(),
                form.getArticleId(),
                form.getJobType(),
                "queued",
                form.getInputJson(),
                "{}",
                form.getMessage(),
                0,
                form.getMaxAttempts(),
                form.getTimeoutSeconds(),
                false,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    private HotspotRefreshOrchestrationService service() {
        return service(null, null);
    }

    private boolean isCollectableChannel(
            TbInspirationChannel channel,
            TbInspirationUserFollowMapper followMapper
    ) throws Exception {
        Method method = HotspotRefreshOrchestrationService.class.getDeclaredMethod(
                "isCollectableChannel",
                TbInspirationChannel.class
        );
        method.setAccessible(true);
        return (Boolean) method.invoke(service(null, followMapper), channel);
    }

    private TbInspirationChannel onFollowSubscriptionChannel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(71L);
        channel.setChannelKey("openai-news");
        channel.setLifecycleStatus("active");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setCollectPolicy("on_follow");
        channel.setCollectMode("rss");
        channel.setConfigJson("""
                {
                  "requestConfig": {
                    "feedUrl": "https://openai.com/news/rss.xml"
                  }
                }
                """);
        return channel;
    }

    private TbInspirationChannel executableChannel() {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setChannelKey("ready-channel");
        channel.setLifecycleStatus("active");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setManualRequired(false);
        channel.setCollectPolicy("scheduled");
        channel.setCollectMode("rss");
        channel.setConfigJson("""
                {
                  "requestConfig": {
                    "feedUrl": "https://example.com/feed.xml"
                  }
                }
                """);
        return channel;
    }

    private HotspotRefreshOrchestrationService service(
            HotspotBuiltinAdapterService builtinAdapterService,
            TbInspirationUserFollowMapper followMapper
    ) {
        HotspotSourceFetchService sourceFetchService = sourceFetchService();
        return new HotspotRefreshOrchestrationService(
                null,
                null,
                sourceFetchService,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                builtinAdapterService,
                followMapper
        );
    }

    private HotspotSourceFetchService sourceFetchService() {
        return new HotspotSourceFetchService(mock(HotspotFetchClient.class));
    }
}
