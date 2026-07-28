package com.pip.studio.module.inspiration.service.collect;

import com.pip.studio.common.constant.BasicConstant;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.model.dto.CommandRefDTO;
import com.pip.studio.module.execution.model.dto.JobRefDTO;
import com.pip.studio.module.execution.model.form.JobCreateForm;
import com.pip.studio.module.execution.service.CommandService;
import com.pip.studio.module.execution.service.JobService;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import com.pip.studio.module.inspiration.service.cache.HotspotRealtimeCacheWriter;
import com.pip.studio.module.inspiration.service.limit.HotspotRateLimitService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 热点调度容量级测试，验证大批到期渠道能分批公平进入队列且不会重复提交。
 */
class HotspotSchedulerCapacityTest {

    /**
     * 单轮调度提交的最大渠道批量。
     */
    private static final int SUBMIT_BATCH_SIZE = 1000;

    /**
     * 调度器允许同时排队或执行的热点 Job 上限。
     */
    private static final int ACTIVE_JOB_CAPACITY = 512;

    @ParameterizedTest(name = "{0} active channels")
    @ValueSource(ints = {500, 1000, 2000, 5000, 8000})
    void dueChannelsEnterQueueWithoutDuplicationOrTailStarvation(int channelCount) {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            CapacityFixture fixture = fixture(channelCount);
            int expectedRounds = (channelCount + ACTIVE_JOB_CAPACITY - 1) / ACTIVE_JOB_CAPACITY;
            int submittedCount = 0;

            for (int round = 0; round < expectedRounds; round++) {
                HotspotRefreshVO result = fixture.service().submitDueSourceRefreshJobs(context(round));
                submittedCount += result.getRefreshedCount();
            }

            assertThat(submittedCount).isEqualTo(channelCount);
            assertThat(fixture.submittedChannelKeys()).hasSize(channelCount);
            assertThat(fixture.submittedJobKeys()).hasSize(channelCount);
            assertThat(fixture.submittedChannelKeys())
                    .contains("channel-0001", "channel-%04d".formatted(channelCount));
            verify(fixture.jobService(), times(expectedRounds)).countActiveHotspotJobs();
            verify(fixture.channelMapper(), times(expectedRounds))
                    .claimDueChannelIds(any(), any(), anyInt(), anyInt(), anyInt(), anyInt(), anyInt());
            verify(fixture.channelMapper(), times(expectedRounds)).selectBatchIds(any());
            verify(fixture.transactionManager(), times(expectedRounds)).commit(any());
        });
    }

    @Test
    void firstActivationOfFiveThousandSubscriptionsIsSubmittedInBoundedRounds() {
        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            int channelCount = 5000;
            CapacityFixture fixture = fixture(activationChannels(channelCount));
            int expectedRounds = (channelCount + ACTIVE_JOB_CAPACITY - 1) / ACTIVE_JOB_CAPACITY;
            int submittedCount = 0;

            for (int round = 0; round < expectedRounds; round++) {
                HotspotRefreshVO result = fixture.service().submitDueSourceRefreshJobs(context(round));
                assertThat(result.getRefreshedCount()).isLessThanOrEqualTo(ACTIVE_JOB_CAPACITY);
                submittedCount += result.getRefreshedCount();
            }

            assertThat(submittedCount).isEqualTo(channelCount);
            assertThat(fixture.submittedChannelKeys()).hasSize(channelCount);
            verify(fixture.jobService(), times(expectedRounds)).countActiveHotspotJobs();
            verify(fixture.transactionManager(), times(expectedRounds)).commit(any());
        });
    }

    @Test
    void manualGlobalRefreshAlsoCommitsEachChannelIndependently() throws Exception {
        CapacityFixture fixture = fixture(2);

        HotspotRefreshVO result = fixture.service().submitRefreshJob(context(0));

        assertThat(result.getExecutedChannelCount()).isEqualTo(2);
        assertThat(result.getFailedCount()).isZero();
        verify(fixture.transactionManager(), times(2)).commit(any());
    }

    private CapacityFixture fixture(int channelCount) throws Exception {
        return fixture(channels(channelCount));
    }

    private CapacityFixture fixture(List<TbInspirationChannel> channels) throws Exception {
        TbInspirationChannelMapper channelMapper = mock(TbInspirationChannelMapper.class);
        HotspotSourceFetchService fetchService = mock(HotspotSourceFetchService.class);
        CommandService commandService = mock(CommandService.class);
        JobService jobService = mock(JobService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<RedissonClient> redissonProvider = mock(ObjectProvider.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        RLock schedulerLock = mock(RLock.class);
        HotspotRealtimeCacheWriter cacheWriter = mock(HotspotRealtimeCacheWriter.class);
        HotspotRateLimitService rateLimitService = mock(HotspotRateLimitService.class);
        PlatformTransactionManager transactionManager = mock(PlatformTransactionManager.class);
        TransactionStatus transactionStatus = mock(TransactionStatus.class);

        Set<String> submittedChannelKeys = ConcurrentHashMap.newKeySet();
        Set<String> submittedJobKeys = ConcurrentHashMap.newKeySet();
        AtomicLong commandSequence = new AtomicLong(1000L);
        AtomicLong jobSequence = new AtomicLong(5000L);

        when(channelMapper.selectList(any())).thenReturn(channels);
        when(channelMapper.claimDueChannelIds(
                any(),
                any(),
                anyInt(),
                anyInt(),
                anyInt(),
                anyInt(),
                anyInt()
        )).thenAnswer(invocation -> {
            int limit = invocation.getArgument(2);
            assertThat(invocation.getArgument(6, Integer.class)).isPositive();
            return channels.stream()
                    .filter(channel -> !submittedChannelKeys.contains(channel.getChannelKey()))
                    .limit(limit)
                    .map(TbInspirationChannel::getId)
                    .toList();
        });
        when(channelMapper.selectBatchIds(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            java.util.Collection<Long> ids = (java.util.Collection<Long>) invocation.getArgument(0);
            Set<Long> selectedIds = Set.copyOf(ids);
            return channels.stream()
                    .filter(channel -> selectedIds.contains(channel.getId()))
                    .toList();
        });
        when(fetchService.hasExecutableConfig(any())).thenReturn(true);
        when(redissonProvider.getIfAvailable()).thenReturn(redissonClient);
        when(redissonClient.getLock(anyString())).thenReturn(schedulerLock);
        when(schedulerLock.tryLock(eq(0L), eq(55L), any())).thenReturn(true);
        when(schedulerLock.isHeldByCurrentThread()).thenReturn(true);
        when(cacheWriter.channelRefreshIssue(any(), anyString(), anyString())).thenReturn(Map.of());
        when(rateLimitService.refreshBatchBudget()).thenReturn(new HotspotRateLimitService.RefreshBatchBudget(
                64,
                4,
                8,
                8,
                "",
                8,
                8,
                SUBMIT_BATCH_SIZE,
                0L,
                900_000L
        ));
        when(rateLimitService.acquireChannelRefresh(any(), anyString()))
                .thenReturn(HotspotRateLimitService.RateLimitResult.passed());
        when(transactionManager.getTransaction(any())).thenReturn(transactionStatus);
        when(jobService.activeHotspotChannelKeys(any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            List<String> candidateKeys = (List<String>) invocation.getArgument(0);
            return candidateKeys.stream()
                    .filter(submittedChannelKeys::contains)
                    .collect(java.util.stream.Collectors.toUnmodifiableSet());
        });
        when(commandService.createCommandRef(any(), any())).thenAnswer(invocation -> command(commandSequence.incrementAndGet()));
        when(jobService.createJobRef(any(), any())).thenAnswer(invocation -> {
            JobCreateForm form = invocation.getArgument(1);
            String channelKey = JsonPayloads.parseJson(form.getInputJson()).path("channel_key").asText("");
            assertThat(channelKey).isNotBlank();
            submittedChannelKeys.add(channelKey);
            submittedJobKeys.add(form.getJobKey());
            return new JobRefDTO(
                    jobSequence.incrementAndGet(),
                    BasicConstant.SYSTEM_WORKSPACE_ID,
                    commandSequence.get(),
                    BasicConstant.SYSTEM_PRINCIPAL_USER_ID,
                    null,
                    form.getInputJson()
            );
        });
        when(jobService.createJobRefsBatch(any(), any())).thenAnswer(invocation -> {
            @SuppressWarnings("unchecked")
            List<JobCreateForm> forms = (List<JobCreateForm>) invocation.getArgument(1);
            List<JobRefDTO> jobs = new ArrayList<>(forms.size());
            for (JobCreateForm form : forms) {
                String channelKey = JsonPayloads.parseJson(form.getInputJson()).path("channel_key").asText("");
                assertThat(channelKey).isNotBlank();
                submittedChannelKeys.add(channelKey);
                submittedJobKeys.add(form.getJobKey());
                jobs.add(new JobRefDTO(
                        jobSequence.incrementAndGet(),
                        BasicConstant.SYSTEM_WORKSPACE_ID,
                        commandSequence.get(),
                        null,
                        form.getJobKey(),
                        "capacity",
                        BasicConstant.SYSTEM_PRINCIPAL_USER_ID,
                        null,
                        null,
                        form.getJobType(),
                        "queued",
                        form.getInputJson(),
                        "{}",
                        "Job 已提交",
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
                ));
            }
            return jobs;
        });

        HotspotRefreshOrchestrationService service = new HotspotRefreshOrchestrationService(
                channelMapper,
                null,
                fetchService,
                null,
                commandService,
                jobService,
                redissonProvider,
                cacheWriter,
                rateLimitService,
                null,
                null,
                null
        );
        service.setChannelSubmissionTransactionManager(transactionManager);
        return new CapacityFixture(
                service,
                channelMapper,
                jobService,
                transactionManager,
                submittedChannelKeys,
                submittedJobKeys
        );
    }

    private List<TbInspirationChannel> channels(int channelCount) {
        LocalDateTime dueTime = LocalDateTime.now().minusMinutes(1);
        return java.util.stream.IntStream.rangeClosed(1, channelCount)
                .mapToObj(index -> {
                    TbInspirationChannel channel = new TbInspirationChannel();
                    channel.setId((long) index);
                    channel.setChannelKey("channel-%04d".formatted(index));
                    channel.setChannelName("Channel " + index);
                    channel.setHotlistEnabled(true);
                    channel.setSubscriptionEnabled(false);
                    channel.setSourceScope("system");
                    channel.setCollectPolicy("always");
                    channel.setCollectMode("json");
                    channel.setAdapterCode("generic_json");
                    channel.setLifecycleStatus("active");
                    channel.setEntryType("executable_channel");
                    channel.setConfigStatus("ready");
                    channel.setComplianceStatus("allowed");
                    channel.setManualRequired(false);
                    channel.setNextCollectTime(dueTime);
                    channel.setRefreshIntervalSeconds(60 + (index % 5) * 60);
                    channel.setConfigJson("""
                            {
                              "schemaVersion": "hotspot-channel-config-v1",
                              "requestConfig": {
                                "apiUrl": "https://example.com/hotlist/%d"
                              }
                            }
                            """.formatted(index));
                    return channel;
                })
                .toList();
    }

    private List<TbInspirationChannel> activationChannels(int channelCount) {
        return channels(channelCount).stream()
                .peek(channel -> {
                    channel.setHotlistEnabled(false);
                    channel.setSubscriptionEnabled(true);
                    channel.setCollectPolicy("on_follow");
                    channel.setCollectMode("rss");
                    channel.setAdapterCode("generic_feed");
                    channel.setMetaJson("""
                            {
                              "collectionRuntime": {
                                "activationStatus": "waiting_activation"
                              }
                            }
                            """);
                    channel.setConfigJson("""
                            {
                              "schemaVersion": "hotspot-channel-config-v1",
                              "requestConfig": {
                                "feedUrl": "https://example.com/feed/%d.xml"
                              }
                            }
                            """.formatted(channel.getId()));
                })
                .toList();
    }

    private WorkspaceRequestContext context(int round) {
        return WorkspaceRequestContext.builder()
                .workspaceId(BasicConstant.SYSTEM_WORKSPACE_ID)
                .operatorUserId(BasicConstant.SYSTEM_PRINCIPAL_USER_ID)
                .requestSource("schedule")
                .traceId("capacity-round-" + round)
                .build();
    }

    private CommandRefDTO command(long commandId) {
        return new CommandRefDTO(
                commandId,
                BasicConstant.SYSTEM_WORKSPACE_ID,
                BasicConstant.SYSTEM_PRINCIPAL_USER_ID,
                null,
                "inspiration.collect_hotspots",
                "schedule",
                "capacity-command-" + commandId,
                "accepted",
                false,
                "normal",
                null,
                "{}",
                null,
                "{}",
                null,
                "{}",
                "",
                "",
                "capacity",
                null,
                null,
                "{}"
        );
    }

    private record CapacityFixture(
            HotspotRefreshOrchestrationService service,
            TbInspirationChannelMapper channelMapper,
            JobService jobService,
            PlatformTransactionManager transactionManager,
            Set<String> submittedChannelKeys,
            Set<String> submittedJobKeys
    ) {
    }
}
