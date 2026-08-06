package com.pip.studio.module.external.hotspot;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.config.GlobalConfig;
import com.baomidou.mybatisplus.core.injector.DefaultSqlInjector;
import com.baomidou.mybatisplus.core.toolkit.GlobalConfigUtils;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;
import com.pip.studio.common.enums.HotspotJobTypeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.execution.entity.TbJob;
import com.pip.studio.module.execution.mapper.TbJobMapper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationCollectRecord;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationCollectRecordMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationConfigProfileMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationItemObservationMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import com.pip.studio.module.inspiration.model.form.InspirationActivationBatchForm;
import com.pip.studio.module.inspiration.model.form.InspirationActivationTargetForm;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationBatchVO;
import com.pip.studio.module.inspiration.model.vo.InspirationActivationProgressVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotAdaptiveRefreshPolicy;
import com.pip.studio.module.inspiration.service.hotspot.HotspotDiscoveryEventPublisher;
import com.pip.studio.module.inspiration.service.hotspot.HotspotPersistenceService;
import com.pip.studio.module.inspiration.service.hotspot.PersistenceExecutionSnapshotFactory;
import com.pip.studio.module.inspiration.service.hotspot.HotspotRefreshOrchestrationService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotSourceFetchService;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.subscription.InspirationActivationPlanService;
import com.pip.studio.module.inspiration.service.subscription.InspirationFollowService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotIdentityService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotTextClassifier;
import com.pip.studio.module.inspiration.service.hotspot.HotspotTrendSnapshotCalculator;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.Test;
import org.redisson.Redisson;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RBucket;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

import java.io.IOException;
import java.io.InputStream;
import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryMXBean;
import java.lang.management.ThreadMXBean;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 真实业务表热点稳态容量验收。
 *
 * <p>该测试在独立 PostgreSQL schema 中执行项目真实 schema 和初始化脚本，使用真实 Mapper、
 * Redis 唤醒队列、生产 Feed HTTP/ROME 解析、去重、归一化、行业关联、采集记录和 Observation。
 * 测试默认不进入普通 {@code mvn test}。稳态验收必须显式设置
 * {@code -Dhotspot.steady.acceptance=true}，首次激活验收必须显式设置
 * {@code -Dhotspot.activation.acceptance=true}。</p>
 */
class HotspotBusinessSteadyStateAcceptanceIT {

    private static final String[] MAPPER_RESOURCES = {
            "mapper/TbInspirationChannelMapper.xml",
            "mapper/TbInspirationChannelItemMapper.xml",
            "mapper/TbHotspotItemMapper.xml",
            "mapper/TbInspirationCollectRecordMapper.xml",
            "mapper/TbInspirationItemObservationMapper.xml",
            "mapper/TbInspirationIndustryRelationMapper.xml",
            "mapper/TbInspirationUserFollowMapper.xml",
            "mapper/TbJobMapper.xml"
    };
    private static final String JOB_TYPE = HotspotJobTypeEnum.GLOBAL_REFRESH.getValue();
    private static final int CHANNELS_PER_PLATFORM = 10;
    private static final int HOTLIST_CHANNELS_PER_PLATFORM = 2;
    private static final long DEFAULT_DURATION_SECONDS = 24L * 60L * 60L;
    private static final long DEFAULT_WARMUP_TIMEOUT_SECONDS = 30L * 60L;
    private static final long DEFAULT_DRAIN_TIMEOUT_SECONDS = 15L * 60L;
    private static final int DEFAULT_CHANNEL_COUNT = 5_000;
    private static final int DEFAULT_ACTIVATION_CORE_HOTLIST_COUNT = 100;
    private static final int ACTIVATION_BATCH_SIZE = 200;
    private static final long ACCEPTANCE_WORKSPACE_ID = 1L;
    private static final long ACCEPTANCE_USER_ID = 1L;
    private static final int DEFAULT_WORKER_COUNT = 64;
    private static final int DEFAULT_DATABASE_POOL_SIZE = 32;
    private static final int DEFAULT_MAX_ACTIVE_JOBS = 512;
    private static final int DEFAULT_CLAIM_BATCH_SIZE = 200;
    private static final int DEFAULT_ITEMS_PER_CHANNEL = 5;
    private static final long DEFAULT_SAMPLE_INTERVAL_SECONDS = 10L;
    private static final double DEFAULT_MINIMUM_SUCCESS_RATE = 0.90D;
    private static final int TRANSIENT_RATE_LIMIT_MODULO = 20;
    private static final int TRANSIENT_TIMEOUT_MODULO = 50;
    private static final int SLOW_SOURCE_MODULO = 10;
    private static final int CONTENT_CHANGE_MODULO = 10;
    private static final int CONTENT_CHANGE_EVERY_REQUESTS = 5;
    private static final int SHARED_HOTSPOT_GROUP_SIZE = 100;

    @Test
    void fiveThousandChannelsRemainStableOnRealBusinessPipeline() throws Exception {
        boolean steadyAcceptance = Boolean.getBoolean("hotspot.steady.acceptance");
        boolean activationAcceptance = Boolean.getBoolean("hotspot.activation.acceptance");
        assertThat(steadyAcceptance || activationAcceptance)
                .as("run with -Dhotspot.steady.acceptance=true or "
                        + "-Dhotspot.activation.acceptance=true")
                .isTrue();
        assertThat(steadyAcceptance && activationAcceptance)
                .as("steady-state and activation acceptance modes are mutually exclusive")
                .isFalse();

        Settings settings = Settings.load(activationAcceptance);
        String runId = settings.runId();
        String schema = (settings.activationMode() ? "hotspot_activation_" : "hotspot_steady_")
                + runId;
        Path outputDirectory = settings.outputDirectory().resolve(runId);
        Files.createDirectories(outputDirectory);
        Path stopFile = outputDirectory.resolve("STOP");
        Path samplesFile = outputDirectory.resolve("resource-samples.csv");
        Path reportFile = outputDirectory.resolve("report.json");
        Files.deleteIfExists(stopFile);
        Files.deleteIfExists(samplesFile);

        createSchema(settings, schema);
        HikariDataSource dataSource = workloadDataSource(settings, schema);
        HikariDataSource monitorDataSource = monitorDataSource(settings, schema);
        RedissonClient redisson = redisson(settings);
        String acceptanceKey = settings.activationMode() ? "activation" : "steady";
        String queueKey = "pip:acceptance:hotspot:" + acceptanceKey + ":" + runId + ":queue";
        String redisSampleKey =
                "pip:acceptance:hotspot:" + acceptanceKey + ":" + runId + ":sample";
        RBlockingQueue<Long> queue = redisson.getBlockingQueue(queueKey);
        queue.delete();

        ExecutorService httpServerExecutor = Executors.newFixedThreadPool(settings.httpServerThreads());
        HttpServer server = startServer(httpServerExecutor, settings);
        HotspotFetchClient fetchClient = fetchClient(settings);
        HotspotSourceFetchService sourceFetchService = new HotspotSourceFetchService(fetchClient);
        SqlSessionFactory sessionFactory = sqlSessionFactory(dataSource);
        Clock clock = Clock.systemUTC();
        RunMetrics metrics = new RunMetrics(runId, schema, settings);
        AtomicBoolean scheduling = new AtomicBoolean(true);
        AtomicBoolean workersRunning = new AtomicBoolean(true);
        ConcurrentHashMap<Long, Long> queuedNanos = new ConcurrentHashMap<>();
        List<Future<?>> workerFutures = new ArrayList<>();
        ExecutorService workers = Executors.newFixedThreadPool(settings.workerCount());
        ExecutorService scheduler = Executors.newSingleThreadExecutor();
        ScheduledExecutorService sampler = Executors.newSingleThreadScheduledExecutor();
        boolean passed = false;
        String terminalReason = "unknown";
        ValidationResult terminalValidation = null;
        Exception executionFailure = null;

        try {
            initializeSchema(dataSource);
            SeedResult seedResult =
                    seedCapacityCatalog(dataSource, settings, runId, server.getAddress().getPort());
            metrics.seedResult = seedResult;
            if (settings.activationMode()) {
                submitActivationPlan(
                        sessionFactory,
                        dataSource,
                        settings,
                        seedResult,
                        metrics,
                        clock
                );
            }
            metrics.walStart = scalarString(
                    monitorDataSource,
                    "SELECT pg_current_wal_lsn()::text"
            );
            writeSampleHeader(samplesFile);

            for (int workerIndex = 0; workerIndex < settings.workerCount(); workerIndex++) {
                String workerId = acceptanceKey + ":" + runId + ":" + (workerIndex + 1);
                workerFutures.add(workers.submit(() -> workerLoop(
                        sessionFactory,
                        dataSource,
                        sourceFetchService,
                        queue,
                        queuedNanos,
                        metrics,
                        settings,
                        clock,
                        workerId,
                        workersRunning
                )));
            }
            Future<?> schedulerFuture = scheduler.submit(() -> schedulerLoop(
                    sessionFactory,
                    queue,
                    queuedNanos,
                    metrics,
                    settings,
                    scheduling
            ));
            sampler.scheduleAtFixedRate(
                    () -> sampleResources(
                            dataSource,
                            monitorDataSource,
                            redisson,
                            queue,
                            redisSampleKey,
                            samplesFile,
                            reportFile,
                            stopFile,
                            metrics,
                            settings
                    ),
                    0L,
                    settings.sampleIntervalSeconds(),
                    TimeUnit.SECONDS
            );

            waitForWarmup(monitorDataSource, metrics, settings, stopFile);
            if (Files.exists(stopFile)) {
                terminalReason = "stopped_during_warmup";
            } else {
                metrics.steadyStartedAt = Instant.now();
                waitForSteadyDuration(metrics, settings, stopFile);
                terminalReason = Files.exists(stopFile) ? "stopped_by_file" : "configured_duration_elapsed";
            }

            metrics.dueBacklogAtSteadyStop = dueBacklog(monitorDataSource);
            scheduling.set(false);
            try {
                schedulerFuture.get(30L, TimeUnit.SECONDS);
            } catch (TimeoutException ex) {
                schedulerFuture.cancel(true);
                scheduler.shutdownNow();
                if (!Files.exists(stopFile)) {
                    throw ex;
                }
                metrics.errors.add("scheduler:stop_timeout_after_stop_request");
            }
            waitForDrain(monitorDataSource, queue, metrics, settings);
            workersRunning.set(false);
            queue.offer(-1L);
            for (Future<?> future : workerFutures) {
                future.get(60L, TimeUnit.SECONDS);
            }
            sampleResources(
                    dataSource,
                    monitorDataSource,
                    redisson,
                    queue,
                    redisSampleKey,
                    samplesFile,
                    reportFile,
                    stopFile,
                    metrics,
                    settings
            );
            metrics.finishedAt = Instant.now();
            metrics.walEnd = scalarString(
                    monitorDataSource,
                    "SELECT pg_current_wal_lsn()::text"
            );
            metrics.walBytes =
                    walBytes(monitorDataSource, metrics.walStart, metrics.walEnd);
            metrics.tableBytes = businessTableBytes(monitorDataSource);
            if (settings.activationMode()) {
                metrics.activationProgress =
                        activationProgress(sessionFactory, settings, metrics.activationPlanId, clock);
            }
            ValidationResult validation =
                    validate(monitorDataSource, queue, metrics, settings);
            terminalValidation = validation;
            passed = validation.isPassed();
            terminalReason = passed ? terminalReason : "validation_failed";
            writeReport(reportFile, metrics, settings, validation, terminalReason, stopFile);

            assertThat(validation.failures())
                    .as(acceptanceKey + " validation failures; report=" + reportFile.toAbsolutePath())
                    .isEmpty();
        } catch (Exception ex) {
            executionFailure = ex;
            terminalReason = "execution_failed";
            throw ex;
        } finally {
            metrics.finishedAt = metrics.finishedAt == null ? Instant.now() : metrics.finishedAt;
            scheduling.set(false);
            workersRunning.set(false);
            sampler.shutdownNow();
            scheduler.shutdownNow();
            workers.shutdownNow();
            fetchClient.closeHttpRuntime();
            server.stop(0);
            shutdown(httpServerExecutor);
            shutdown(sampler);
            shutdown(scheduler);
            shutdown(workers);
            queue.delete();
            try {
                redisson.<String>getBucket(redisSampleKey).delete();
            } catch (Exception ignored) {
                // Redis key has TTL and is isolated by run ID.
            }
            redisson.shutdown();
            dataSource.close();
            monitorDataSource.close();
            if (!settings.keepSchema()) {
                dropSchema(settings, schema);
            }
            if (terminalValidation == null) {
                List<String> failures = new ArrayList<>();
                failures.add("运行未到达最终验收阶段，terminalReason=" + terminalReason);
                if (executionFailure != null) {
                    failures.add("executionFailure=" + safeMessage(executionFailure));
                }
                terminalValidation = ValidationResult.failed(failures);
                writeReport(
                        reportFile,
                        metrics,
                        settings,
                        terminalValidation,
                        terminalReason,
                        stopFile
                );
            }
            System.out.printf(
                    Locale.ROOT,
                    "hotspot_%s_acceptance run_id=%s passed=%s report=%s%n",
                    acceptanceKey,
                    runId,
                    passed,
                    reportFile.toAbsolutePath()
            );
        }
    }

    private void schedulerLoop(
            SqlSessionFactory sessionFactory,
            RBlockingQueue<Long> queue,
            ConcurrentHashMap<Long, Long> queuedNanos,
            RunMetrics metrics,
            Settings settings,
            AtomicBoolean scheduling
    ) {
        while (scheduling.get() && !Thread.currentThread().isInterrupted()) {
            try (SqlSession session = sessionFactory.openSession(false)) {
                TbJobMapper jobMapper = session.getMapper(TbJobMapper.class);
                long activeJobs = value(jobMapper.countActiveHotspotJobs());
                int capacity = (int) Math.max(0L, settings.maxActiveJobs() - activeJobs);
                if (capacity <= 0) {
                    session.rollback();
                    sleep(20L);
                    continue;
                }
                int limit = Math.min(settings.claimBatchSize(), capacity);
                TbInspirationChannelMapper channelMapper =
                        session.getMapper(TbInspirationChannelMapper.class);
                LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
                List<Long> channelIds = channelMapper.claimDueChannelIds(
                        now,
                        now.plusSeconds(120L),
                        limit,
                        Math.max(1, limit * 35 / 100),
                        Math.max(0, limit * 25 / 100),
                        Math.max(0, limit * 30 / 100),
                        Math.max(0, limit - limit * 90 / 100)
                );
                if (channelIds == null || channelIds.isEmpty()) {
                    session.commit();
                    sleep(50L);
                    continue;
                }
                List<TbInspirationChannel> channels = channelMapper.selectBatchIds(channelIds);
                Map<Long, TbInspirationChannel> channelsById = new LinkedHashMap<>();
                for (TbInspirationChannel channel : channels) {
                    channelsById.put(channel.getId(), channel);
                }
                List<TbJob> jobs = new ArrayList<>();
                for (Long channelId : channelIds) {
                    TbInspirationChannel channel = channelsById.get(channelId);
                    if (channel == null) {
                        continue;
                    }
                    TbJob job = queuedJob(channel, metrics);
                    jobs.add(job);
                }
                jobMapper.insertBatchIgnoreDuplicate(jobs);
                session.commit();
                long queuedAt = System.nanoTime();
                for (TbJob job : jobs) {
                    queuedNanos.put(job.getId(), queuedAt);
                    queue.put(job.getId());
                    metrics.scheduled.increment();
                    metrics.peakQueueDepth.accumulateAndGet(queue.size(), Math::max);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                metrics.schedulerFailures.increment();
                metrics.errors.add("scheduler:" + safeMessage(ex));
                sleep(200L);
            }
        }
    }

    private TbJob queuedJob(TbInspirationChannel channel, RunMetrics metrics) {
        long jobId = IdWorker.getId();
        String triggerType = activationPending(channel)
                ? HotspotCollectTriggerTypeEnum.FIRST_FOLLOW.getValue()
                : HotspotCollectTriggerTypeEnum.SCHEDULE.getValue();
        ObjectNode input = JsonPayloads.objectNode();
        input.put("channel_key", channel.getChannelKey());
        input.put("source", triggerType);
        input.put("run_id", metrics.runId);
        TbJob job = new TbJob();
        job.setId(jobId);
        job.setWorkspaceId(0L);
        job.setCommandId(null);
        job.setParentJobId(null);
        job.setJobKey("steady:" + metrics.runId + ":" + channel.getId() + ":" + jobId);
        job.setTraceId("steady:" + metrics.runId);
        job.setUserId(0L);
        job.setType(JOB_TYPE);
        job.setStatus("queued");
        job.setInputJson(JsonPayloads.toJsonString(input));
        job.setOutputJson("{}");
        job.setMessage(metrics.settings.activationMode()
                ? "热点首次订阅激活验收"
                : "热点稳态容量验收");
        job.setAttempts(0);
        job.setMaxAttempts(1);
        job.setTimeoutSeconds(300);
        job.setCancelRequested(false);
        return job;
    }

    private void workerLoop(
            SqlSessionFactory sessionFactory,
            HikariDataSource dataSource,
            HotspotSourceFetchService sourceFetchService,
            RBlockingQueue<Long> queue,
            ConcurrentHashMap<Long, Long> queuedNanos,
            RunMetrics metrics,
            Settings settings,
            Clock clock,
            String workerId,
            AtomicBoolean workersRunning
    ) {
        while ((workersRunning.get() || !queue.isEmpty()) && !Thread.currentThread().isInterrupted()) {
            Long jobId;
            try {
                jobId = queue.poll(1L, TimeUnit.SECONDS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            }
            if (jobId == null) {
                continue;
            }
            if (jobId < 0L) {
                return;
            }
            metrics.dequeued.increment();
            String executionToken = UUID.randomUUID().toString();
            if (!markJobRunning(dataSource, jobId, workerId, executionToken)) {
                metrics.duplicateWakeups.increment();
                queuedNanos.remove(jobId);
                continue;
            }
            long jobStartedNanos = System.nanoTime();
            TbInspirationChannel channel = null;
            TbInspirationCollectRecord run = null;
            HotspotFetchResult fetchResult = null;
            try {
                StartContext started = startRun(sessionFactory, jobId, workerId, executionToken, clock);
                channel = started.channel();
                run = started.run();
                long fetchStartedNanos = System.nanoTime();
                fetchResult = sourceFetchService.fetchResult(
                        fetchChannel(channel, settings.itemsPerChannel()),
                        settings.itemsPerChannel()
                );
                metrics.fetchMillis.add(elapsedMillis(fetchStartedNanos));
                long persistStartedNanos = System.nanoTime();
                PersistContext persisted = persistSuccess(
                        sessionFactory,
                        jobId,
                        workerId,
                        executionToken,
                        channel.getId(),
                        run.getId(),
                        fetchResult,
                        clock
                );
                metrics.persistMillis.add(elapsedMillis(persistStartedNanos));
                metrics.succeeded.increment();
                metrics.fetched.add(persisted.result().fetchedCount());
                metrics.inserted.add(persisted.result().insertedCount());
                metrics.updated.add(persisted.result().updatedCount());
                metrics.unchanged.add(persisted.result().unchangedCount());
                metrics.normalized.add(persisted.result().normalizedCount());
                metrics.observations.add(persisted.result().observationCount());
            } catch (Exception ex) {
                metrics.failed.increment();
                metrics.errors.add("job:" + jobId + ":" + safeMessage(ex));
                finishFailure(
                        sessionFactory,
                        jobId,
                        workerId,
                        executionToken,
                        run == null ? null : run.getId(),
                        channel == null ? null : channel.getId(),
                        fetchResult,
                        ex,
                        clock
                );
            } finally {
                metrics.jobMillis.add(elapsedMillis(jobStartedNanos));
                Long queuedAt = queuedNanos.remove(jobId);
                if (queuedAt != null) {
                    metrics.dueToFinishedMillis.add(elapsedMillis(queuedAt));
                }
            }
        }
    }

    private StartContext startRun(
            SqlSessionFactory sessionFactory,
            long jobId,
            String workerId,
            String executionToken,
            Clock clock
    ) {
        try (SqlSession session = sessionFactory.openSession(false)) {
            TbJob job = session.getMapper(TbJobMapper.class).selectById(jobId);
            String channelKey = JsonPayloads.parseJson(job.getInputJson())
                    .path("channel_key")
                    .asText("");
            String triggerType = JsonPayloads.parseJson(job.getInputJson())
                    .path("source")
                    .asText(HotspotCollectTriggerTypeEnum.SCHEDULE.getValue());
            TbInspirationChannelMapper channelMapper =
                    session.getMapper(TbInspirationChannelMapper.class);
            TbInspirationChannel channel = channelMapper.selectOne(
                    new com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper<TbInspirationChannel>()
                            .eq(TbInspirationChannel::getChannelKey, channelKey)
                            .last("limit 1")
            );
            HotspotPersistenceService service = persistenceService(session, clock);
            HotspotCollectExecutionContext context = new HotspotCollectExecutionContext(
                    jobId,
                    executionToken,
                    0L,
                    0L,
                    triggerType
            );
            TbInspirationCollectRecord run = service.startRun(channel, context);
            session.commit();
            return new StartContext(channel, run, workerId);
        } catch (Exception ex) {
            throw new IllegalStateException("start run failed", ex);
        }
    }

    private boolean activationPending(TbInspirationChannel channel) {
        return channel != null
                && Boolean.TRUE.equals(channel.getSubscriptionEnabled())
                && !Boolean.TRUE.equals(channel.getHotlistEnabled())
                && "waiting_activation".equals(
                JsonPayloads.parseJson(channel.getMetaJson())
                        .path("collectionRuntime")
                        .path("activationStatus")
                        .asText("")
        );
    }

    private PersistContext persistSuccess(
            SqlSessionFactory sessionFactory,
            long jobId,
            String workerId,
            String executionToken,
            long channelId,
            long runId,
            HotspotFetchResult fetchResult,
            Clock clock
    ) {
        try (SqlSession session = sessionFactory.openSession(false)) {
            TbInspirationChannel channel =
                    session.getMapper(TbInspirationChannelMapper.class).selectById(channelId);
            TbInspirationCollectRecord run =
                    session.getMapper(TbInspirationCollectRecordMapper.class).selectById(runId);
            HotspotPersistenceService service = persistenceService(session, clock);
            HotspotPersistenceService.PersistResult result = fetchResult.notModified()
                    ? HotspotPersistenceService.PersistResult.empty()
                    : service.persistFetchedItems(
                    channel,
                    run,
                    fetchResult.items(),
                    Boolean.TRUE.equals(channel.getHotlistEnabled())
            );
            service.markRunSuccess(
                    run,
                    result,
                    Boolean.TRUE.equals(channel.getHotlistEnabled()) && !fetchResult.partial(),
                    fetchResult
            );
            int finished = session.getMapper(TbJobMapper.class).finishRunningHotspotJob(
                    jobId,
                    workerId,
                    executionToken,
                    "completed",
                    "{\"status\":\"completed\"}",
                    "热点稳态容量验收完成",
                    Instant.now().toString()
            );
            if (finished != 1) {
                throw new IllegalStateException("job fencing rejected success");
            }
            session.commit();
            return new PersistContext(result);
        } catch (Exception ex) {
            throw new IllegalStateException("persist success failed", ex);
        }
    }

    private void finishFailure(
            SqlSessionFactory sessionFactory,
            long jobId,
            String workerId,
            String executionToken,
            Long runId,
            Long channelId,
            HotspotFetchResult fetchResult,
            Exception failure,
            Clock clock
    ) {
        try (SqlSession session = sessionFactory.openSession(false)) {
            if (runId != null && channelId != null) {
                TbInspirationCollectRecord run =
                        session.getMapper(TbInspirationCollectRecordMapper.class).selectById(runId);
                if (run != null && "running".equals(run.getStatus())) {
                    persistenceService(session, clock).markRunFailed(
                            run,
                            "steady_state_failure",
                            safeMessage(failure)
                    );
                }
            }
            session.getMapper(TbJobMapper.class).finishRunningHotspotJob(
                    jobId,
                    workerId,
                    executionToken,
                    "failed",
                    "{\"status\":\"failed\"}",
                    safeMessage(failure),
                    Instant.now().toString()
            );
            session.commit();
        } catch (Exception ignored) {
            forceFinishFailedJob(sessionFactory, jobId, workerId, executionToken, failure);
        }
    }

    private void forceFinishFailedJob(
            SqlSessionFactory sessionFactory,
            long jobId,
            String workerId,
            String executionToken,
            Exception failure
    ) {
        try (SqlSession session = sessionFactory.openSession(false)) {
            session.getMapper(TbJobMapper.class).finishRunningHotspotJob(
                    jobId,
                    workerId,
                    executionToken,
                    "failed",
                    "{\"status\":\"failed\"}",
                    safeMessage(failure),
                    Instant.now().toString()
            );
            session.commit();
        } catch (Exception ignored) {
            // Final validation reports any remaining running job or collect record.
        }
    }

    private HotspotFetchChannelDTO fetchChannel(TbInspirationChannel channel, int limit) {
        ObjectNode config = JsonPayloads.parseJson(channel.getConfigJson()).isObject()
                ? (ObjectNode) JsonPayloads.parseJson(channel.getConfigJson()).deepCopy()
                : JsonPayloads.objectNode();
        config.set("fetchCheckpoint", JsonPayloads.parseJson(channel.getFetchCheckpointJson()));
        String platformKey = config.path("platformKey").asText("");
        return new HotspotFetchChannelDTO(
                channel.getChannelKey(),
                channel.getChannelName(),
                channel.getCollectMode(),
                channel.getHomeUrl(),
                JsonPayloads.toJsonString(config),
                platformKey,
                config.path("boardKey").asText(channel.getChannelKey()),
                "hot_list",
                "realtime",
                "global",
                "zh-CN",
                "article",
                limit,
                "UTC",
                channel.getId(),
                channel.getSourceKind(),
                Boolean.TRUE.equals(channel.getHotlistEnabled()),
                Boolean.TRUE.equals(channel.getSubscriptionEnabled()),
                Boolean.TRUE.equals(channel.getHotlistEnabled()) ? "hotlist" : ""
        );
    }

    private HotspotPersistenceService persistenceService(SqlSession session, Clock clock) {
        return new HotspotPersistenceService(
                session.getMapper(TbHotspotItemMapper.class),
                session.getMapper(TbInspirationPlatformMapper.class),
                session.getMapper(TbInspirationChannelMapper.class),
                session.getMapper(TbInspirationChannelItemMapper.class),
                session.getMapper(TbInspirationCollectRecordMapper.class),
                session.getMapper(TbInspirationItemObservationMapper.class),
                session.getMapper(TbInspirationIndustryMapper.class),
                session.getMapper(TbInspirationIndustryRelationMapper.class),
                session.getMapper(TbInspirationConfigProfileMapper.class),
                new HotspotIdentityService(),
                new HotspotTextClassifier(),
                new HotspotTrendSnapshotCalculator(),
                new InspirationMediaCodec(),
                new PersistenceExecutionSnapshotFactory(
                        session.getMapper(TbInspirationConfigProfileMapper.class),
                        session.getMapper(TbInspirationPlatformMapper.class),
                        new HotspotIdentityService()
                ),
                null,
                new HotspotAdaptiveRefreshPolicy(clock),
                new HotspotDiscoveryEventPublisher(event -> {
                }),
                clock
        );
    }

    private boolean markJobRunning(
            HikariDataSource dataSource,
            long jobId,
            String workerId,
            String executionToken
    ) {
        String now = Instant.now().toString();
        String lease = Instant.now().plusSeconds(300L).toString();
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("""
                     UPDATE tb_job
                     SET f_status = 'running',
                         f_worker_id = ?,
                         f_execution_token = ?,
                         f_lease_owner = ?,
                         f_started_at = ?,
                         f_lease_expires_at = ?,
                         f_lease_expire_time = ?,
                         f_last_heartbeat_time = ?,
                         f_update_time = CURRENT_TIMESTAMP
                     WHERE f_id = ?
                       AND f_type = ?
                       AND f_status = 'queued'
                       AND f_deleted = 0
                     """)) {
            statement.setString(1, workerId);
            statement.setString(2, executionToken);
            statement.setString(3, workerId);
            statement.setString(4, now);
            statement.setString(5, lease);
            statement.setString(6, lease);
            statement.setString(7, now);
            statement.setLong(8, jobId);
            statement.setString(9, JOB_TYPE);
            return statement.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new IllegalStateException("mark job running failed", ex);
        }
    }

    private void waitForWarmup(
            HikariDataSource dataSource,
            RunMetrics metrics,
            Settings settings,
            Path stopFile
    ) {
        long expectedChannelCount = metrics.seedResult == null
                ? settings.channelCount()
                : metrics.seedResult.totalChannelCount();
        Instant deadline = Instant.now().plusSeconds(settings.warmupTimeoutSeconds());
        while (Instant.now().isBefore(deadline) && !Files.exists(stopFile)) {
            long initialized = scalarLong(
                    dataSource,
                    "SELECT count(*) FROM tb_inspiration_channel "
                            + "WHERE f_lifecycle_status = 'active' "
                            + "AND f_last_collect_record_id IS NOT NULL "
                            + "AND f_deleted = 0"
            );
            metrics.warmupCompletedChannels.set(initialized);
            if (initialized >= expectedChannelCount) {
                metrics.warmupFinishedAt = Instant.now();
                return;
            }
            sleep(500L);
        }
        if (!Files.exists(stopFile)) {
            throw new IllegalStateException(
                    "warmup timeout, completed=" + metrics.warmupCompletedChannels.get()
            );
        }
    }

    private void waitForSteadyDuration(RunMetrics metrics, Settings settings, Path stopFile) {
        Instant deadline = metrics.steadyStartedAt.plusSeconds(settings.durationSeconds());
        while (Instant.now().isBefore(deadline) && !Files.exists(stopFile)) {
            sleep(500L);
        }
    }

    private void waitForDrain(
            HikariDataSource dataSource,
            RBlockingQueue<Long> queue,
            RunMetrics metrics,
            Settings settings
    ) {
        Instant deadline = Instant.now().plusSeconds(settings.drainTimeoutSeconds());
        while (Instant.now().isBefore(deadline)) {
            long activeJobs = activeJobCount(dataSource);
            if (activeJobs == 0L && queue.isEmpty()) {
                metrics.drainFinishedAt = Instant.now();
                return;
            }
            sleep(200L);
        }
        throw new IllegalStateException(
                "drain timeout, activeJobs=" + activeJobCount(dataSource) + ", queue=" + queue.size()
        );
    }

    private ValidationResult validate(
            HikariDataSource dataSource,
            RBlockingQueue<Long> queue,
            RunMetrics metrics,
            Settings settings
    ) {
        List<String> failures = new ArrayList<>();
        long expectedChannelCount = metrics.seedResult == null
                ? settings.channelCount()
                : metrics.seedResult.totalChannelCount();
        long activeChannels = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_inspiration_channel "
                        + "WHERE f_lifecycle_status = 'active' AND f_deleted = 0"
        );
        long jobs = scalarLong(dataSource, "SELECT count(*) FROM tb_job");
        long completed = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_job WHERE f_status = 'completed' AND f_deleted = 0"
        );
        long failed = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_job WHERE f_status = 'failed' AND f_deleted = 0"
        );
        long runningJobs = activeJobCount(dataSource);
        long runningRecords = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_inspiration_collect_record "
                        + "WHERE f_status = 'running' AND f_deleted = 0"
        );
        long channelItems = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_inspiration_channel_item WHERE f_deleted = 0"
        );
        long hotspots = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_hotspot_item WHERE f_deleted = 0"
        );
        long observations = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_inspiration_item_observation"
        );
        long industryRelations = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_inspiration_industry_relation WHERE f_deleted = 0"
        );
        long duplicateChannelFacts = scalarLong(dataSource, """
                SELECT count(*)
                FROM (
                    SELECT f_channel_id, f_channel_item_key
                    FROM tb_inspiration_channel_item
                    WHERE f_deleted = 0
                    GROUP BY f_channel_id, f_channel_item_key
                    HAVING count(*) > 1
                ) duplicate
                """);
        long duplicateActiveJobs = scalarLong(dataSource, """
                SELECT count(*)
                FROM (
                    SELECT f_input_json::jsonb ->> 'channel_key' AS channel_key
                    FROM tb_job
                    WHERE f_status IN ('queued', 'running')
                      AND f_deleted = 0
                    GROUP BY f_input_json::jsonb ->> 'channel_key'
                    HAVING count(*) > 1
                ) duplicate
                """);
        double successRate = jobs == 0L ? 0D : (double) completed / (double) jobs;

        require(failures, activeChannels == expectedChannelCount,
                "active channel count mismatch: " + activeChannels);
        require(failures, metrics.warmupCompletedChannels.get() == expectedChannelCount,
                "warmup did not cover every channel: " + metrics.warmupCompletedChannels.get());
        require(failures, jobs > 0L, "no business jobs were created");
        require(failures, completed + failed == jobs,
                "non-terminal jobs remain: jobs=" + jobs + ", terminal=" + (completed + failed));
        require(failures, runningJobs == 0L, "running or queued jobs remain: " + runningJobs);
        require(failures, runningRecords == 0L, "running collect records remain: " + runningRecords);
        require(failures, queue.isEmpty(), "Redis queue is not empty: " + queue.size());
        require(failures, successRate >= settings.minimumSuccessRate(),
                "success rate too low: " + successRate);
        require(failures, channelItems > 0L, "no channel facts were persisted");
        require(failures, hotspots > 0L, "no normalized hotspots were persisted");
        require(failures, observations > 0L, "no observations were persisted");
        require(failures, industryRelations > 0L, "no industry relations were persisted");
        require(failures, duplicateChannelFacts == 0L,
                "duplicate channel facts detected: " + duplicateChannelFacts);
        require(failures, duplicateActiveJobs == 0L,
                "duplicate active jobs detected: " + duplicateActiveJobs);
        require(failures, metrics.schedulerFailures.sum() == 0L,
                "scheduler failures detected: " + metrics.schedulerFailures.sum());
        require(failures, metrics.dueBacklogAtSteadyStop <= settings.maxActiveJobs(),
                "due backlog exceeds active-job recovery window: " + metrics.dueBacklogAtSteadyStop);
        if (settings.activationMode()) {
            validateActivation(dataSource, metrics, settings, failures);
        }
        if (settings.requireFailureRecovery()) {
            validateFailureRecovery(dataSource, metrics, failures);
        }

        metrics.finalFacts = new FinalFacts(
                activeChannels,
                jobs,
                completed,
                failed,
                successRate,
                channelItems,
                hotspots,
                observations,
                industryRelations,
                duplicateChannelFacts,
                duplicateActiveJobs,
                runningJobs,
                runningRecords
        );
        return failures.isEmpty() ? ValidationResult.passed() : ValidationResult.failed(failures);
    }

    private void validateActivation(
            HikariDataSource dataSource,
            RunMetrics metrics,
            Settings settings,
            List<String> failures
    ) {
        String planId = value(metrics.activationPlanId).replace("'", "''");
        long planFollows = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_inspiration_user_follow "
                        + "WHERE f_activation_plan_id = '" + planId + "' "
                        + "AND f_follow_status = 'active' AND f_deleted = 0"
        );
        long duplicateFollows = scalarLong(dataSource, """
                SELECT count(*)
                FROM (
                    SELECT f_workspace_id, f_user_id, f_target_type, f_target_id
                    FROM tb_inspiration_user_follow
                    WHERE f_deleted = 0
                    GROUP BY f_workspace_id, f_user_id, f_target_type, f_target_id
                    HAVING count(*) > 1
                ) duplicate
                """);
        long firstFollowRecords = scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_inspiration_collect_record "
                        + "WHERE f_trigger_type = 'first_follow' AND f_deleted = 0"
        );
        long readyActivationChannels = scalarLong(dataSource, """
                SELECT count(*)
                FROM tb_inspiration_channel
                WHERE f_meta_json::jsonb ->> 'acceptanceRole' = 'activation_subscription'
                  AND f_meta_json::jsonb -> 'collectionRuntime' ->> 'activationStatus' = 'ready'
                  AND f_deleted = 0
                """);
        long subscriptionFacts = scalarLong(dataSource, """
                SELECT count(*)
                FROM tb_inspiration_channel_item item
                JOIN tb_inspiration_channel channel
                  ON channel.f_id = item.f_channel_id
                 AND channel.f_deleted = 0
                WHERE channel.f_meta_json::jsonb ->> 'acceptanceRole' = 'activation_subscription'
                  AND item.f_deleted = 0
                """);
        long completedCoreHotlists = scalarLong(dataSource, """
                SELECT count(*)
                FROM tb_inspiration_channel channel
                JOIN tb_inspiration_collect_record record
                  ON record.f_id = channel.f_last_collect_record_id
                 AND record.f_deleted = 0
                WHERE channel.f_meta_json::jsonb ->> 'acceptanceRole' = 'core_hotlist'
                  AND record.f_status = 'succeeded'
                  AND channel.f_deleted = 0
                """);
        metrics.activationPlanFollowCount = planFollows;
        metrics.activationDuplicateFollowCount = duplicateFollows;
        metrics.activationFirstFollowRecordCount = firstFollowRecords;
        metrics.activationReadyChannelCount = readyActivationChannels;
        metrics.activationSubscriptionFactCount = subscriptionFacts;
        metrics.activationCompletedCoreHotlistCount = completedCoreHotlists;

        require(failures, metrics.activationAcceptedCount == settings.channelCount(),
                "activation accepted count mismatch: " + metrics.activationAcceptedCount);
        require(failures, metrics.activationFailedCount == 0L,
                "activation submission failures: " + metrics.activationFailedCount);
        require(failures, metrics.activationWaitingCountAtSubmission == settings.channelCount(),
                "waiting activation count mismatch after submission: "
                        + metrics.activationWaitingCountAtSubmission);
        require(failures, planFollows == settings.channelCount(),
                "activation follow count mismatch: " + planFollows);
        require(failures, duplicateFollows == 0L,
                "duplicate activation follows detected: " + duplicateFollows);
        require(failures, firstFollowRecords == settings.channelCount(),
                "first_follow collect record count mismatch: " + firstFollowRecords);
        require(failures, readyActivationChannels == settings.channelCount(),
                "ready activation channel count mismatch: " + readyActivationChannels);
        require(failures, subscriptionFacts > 0L,
                "activation subscriptions persisted no channel facts");
        require(failures, completedCoreHotlists == settings.activationCoreHotlistCount(),
                "core hotlists did not finish during activation: " + completedCoreHotlists);

        InspirationActivationProgressVO progress = metrics.activationProgress;
        require(failures, progress != null, "activation progress was not queried");
        if (progress != null) {
            require(failures, Boolean.TRUE.equals(progress.getFinished()),
                    "activation progress is not terminal");
            require(failures, progress.getTotalCount() == settings.channelCount(),
                    "activation progress total mismatch: " + progress.getTotalCount());
            require(failures, progress.getCompletedCount() == settings.channelCount(),
                    "activation progress completed mismatch: " + progress.getCompletedCount());
            require(failures, progress.getFailedCount() == 0,
                    "activation progress contains failures: " + progress.getFailedCount());
            require(failures, progress.getCancelledCount() == 0,
                    "activation progress contains cancellations: " + progress.getCancelledCount());
            require(failures, progress.getRunningCount() == 0 && progress.getPendingCount() == 0,
                    "activation progress contains non-terminal rows: running="
                            + progress.getRunningCount() + ", pending=" + progress.getPendingCount());
        }
    }

    private void validateFailureRecovery(
            HikariDataSource dataSource,
            RunMetrics metrics,
            List<String> failures
    ) {
        long initiallyFailedChannels = scalarLong(dataSource, """
                SELECT count(DISTINCT f_channel_id)
                FROM tb_inspiration_collect_record
                WHERE f_status IN ('failed', 'timeout', 'partial_failed')
                  AND f_deleted = 0
                """);
        long recoveredChannels = scalarLong(dataSource, """
                SELECT count(*)
                FROM (
                    SELECT DISTINCT failed.f_channel_id
                    FROM tb_inspiration_collect_record failed
                    JOIN tb_inspiration_channel channel
                      ON channel.f_id = failed.f_channel_id
                     AND channel.f_deleted = 0
                    JOIN tb_inspiration_collect_record latest
                      ON latest.f_id = channel.f_last_collect_record_id
                     AND latest.f_deleted = 0
                    WHERE failed.f_status IN ('failed', 'timeout', 'partial_failed')
                      AND failed.f_deleted = 0
                      AND latest.f_status = 'succeeded'
                ) recovered
                """);
        long latestFailedChannels = scalarLong(dataSource, """
                SELECT count(*)
                FROM tb_inspiration_channel channel
                JOIN tb_inspiration_collect_record latest
                  ON latest.f_id = channel.f_last_collect_record_id
                 AND latest.f_deleted = 0
                WHERE latest.f_status IN ('failed', 'timeout', 'partial_failed')
                  AND channel.f_deleted = 0
                """);
        metrics.initiallyFailedChannelCount = initiallyFailedChannels;
        metrics.recoveredChannelCount = recoveredChannels;
        metrics.latestFailedChannelCount = latestFailedChannels;
        require(failures, initiallyFailedChannels > 0L,
                "failure recovery mode did not inject any failed channel");
        require(failures, recoveredChannels == initiallyFailedChannels,
                "not every failed channel recovered: failed=" + initiallyFailedChannels
                        + ", recovered=" + recoveredChannels);
        require(failures, latestFailedChannels == 0L,
                "channels still end in failed state: " + latestFailedChannels);
    }

    private void sampleResources(
            HikariDataSource workloadDataSource,
            HikariDataSource monitorDataSource,
            RedissonClient redisson,
            RBlockingQueue<Long> queue,
            String redisSampleKey,
            Path samplesFile,
            Path reportFile,
            Path stopFile,
            RunMetrics metrics,
            Settings settings
    ) {
        try {
            Instant sampledAt = Instant.now();
            long queryStarted = System.nanoTime();
            long dueBacklog = dueBacklog(monitorDataSource);
            long activeJobs = activeJobCount(monitorDataSource);
            long completedJobs = scalarLong(
                    monitorDataSource,
                    "SELECT count(*) FROM tb_job WHERE f_status = 'completed' AND f_deleted = 0"
            );
            long failedJobs = scalarLong(
                    monitorDataSource,
                    "SELECT count(*) FROM tb_job WHERE f_status = 'failed' AND f_deleted = 0"
            );
            long dbQueryMillis = elapsedMillis(queryStarted);
            long redisStarted = System.nanoTime();
            RBucket<String> sampleBucket = redisson.getBucket(redisSampleKey);
            sampleBucket.set(sampledAt.toString(), 60L, TimeUnit.SECONDS);
            long redisMillis = elapsedMillis(redisStarted);
            MemoryMXBean memory = ManagementFactory.getMemoryMXBean();
            ThreadMXBean threads = ManagementFactory.getThreadMXBean();
            long heapUsed = memory.getHeapMemoryUsage().getUsed();
            long heapCommitted = memory.getHeapMemoryUsage().getCommitted();
            long gcCount = ManagementFactory.getGarbageCollectorMXBeans().stream()
                    .mapToLong(GarbageCollectorMXBean::getCollectionCount)
                    .filter(value -> value >= 0L)
                    .sum();
            long gcMillis = ManagementFactory.getGarbageCollectorMXBeans().stream()
                    .mapToLong(GarbageCollectorMXBean::getCollectionTime)
                    .filter(value -> value >= 0L)
                    .sum();
            com.sun.management.OperatingSystemMXBean operatingSystem =
                    (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            ResourceSample sample = new ResourceSample(
                    sampledAt,
                    metrics.steadyStartedAt == null ? "warmup" : "steady",
                    dueBacklog,
                    activeJobs,
                    queue.size(),
                    completedJobs,
                    failedJobs,
                    heapUsed,
                    heapCommitted,
                    threads.getThreadCount(),
                    operatingSystem.getProcessCpuLoad(),
                    operatingSystem.getCpuLoad(),
                    gcCount,
                    gcMillis,
                    workloadDataSource.getHikariPoolMXBean().getActiveConnections(),
                    workloadDataSource.getHikariPoolMXBean().getIdleConnections(),
                    workloadDataSource.getHikariPoolMXBean().getThreadsAwaitingConnection(),
                    dbQueryMillis,
                    redisMillis
            );
            metrics.samples.add(sample);
            metrics.maxDueBacklog.accumulateAndGet(dueBacklog, Math::max);
            metrics.maxActiveJobs.accumulateAndGet(activeJobs, Math::max);
            metrics.peakQueueDepth.accumulateAndGet(queue.size(), Math::max);
            metrics.maxHeapUsed.accumulateAndGet(heapUsed, Math::max);
            metrics.maxThreadCount.accumulateAndGet(sample.threadCount(), Math::max);
            metrics.maxDatabasePending.accumulateAndGet(sample.databasePending(), Math::max);
            appendSample(samplesFile, sample);
            writeReport(
                    reportFile,
                    metrics,
                    settings,
                    ValidationResult.inProgress(),
                    Files.exists(stopFile) ? "stop_requested" : "running",
                    stopFile
            );
        } catch (Exception ex) {
            metrics.samplerFailures.increment();
            metrics.errors.add("sampler:" + safeMessage(ex));
        }
    }

    private void initializeSchema(HikariDataSource dataSource) {
        executeScript(dataSource, Path.of("sql/execution/01_schema.sql"));
        executeScript(dataSource, Path.of("sql/inspiration/01_schema.sql"));
        executeScript(dataSource, Path.of("sql/inspiration/02_platform.sql"));
        executeScript(dataSource, Path.of("sql/inspiration/03_platform_logo.sql"));
        executeScript(dataSource, Path.of("sql/inspiration/04_channel_hotlist.sql"));
        executeScript(dataSource, Path.of("sql/inspiration/05_channel_subscription.sql"));
        executeScript(dataSource, Path.of("sql/inspiration/06_channel_template.sql"));
        executeScript(dataSource, Path.of("sql/inspiration/07_init_data.sql"));
        execute(dataSource, """
                UPDATE tb_inspiration_channel
                SET f_lifecycle_status = 'disabled',
                    f_collect_policy = 'manual',
                    f_next_collect_time = (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') + interval '30 days'
                """);
    }

    private SeedResult seedCapacityCatalog(
            HikariDataSource dataSource,
            Settings settings,
            String runId,
            int serverPort
    ) {
        if (settings.channelCount() % CHANNELS_PER_PLATFORM != 0) {
            throw new IllegalArgumentException(
                    "channelCount must be divisible by " + CHANNELS_PER_PLATFORM
            );
        }
        int platformCount = settings.channelCount() / CHANNELS_PER_PLATFORM;
        if (settings.activationMode()
                && settings.activationCoreHotlistCount() > platformCount) {
            throw new IllegalArgumentException(
                    "activationCoreHotlistCount must not exceed platform count"
            );
        }
        String platformSql = """
                INSERT INTO tb_inspiration_platform (
                    f_id,
                    f_platform_key,
                    f_platform_name,
                    f_platform_type,
                    f_default_region,
                    f_default_language,
                    f_default_timezone,
                    f_lifecycle_status,
                    f_sort_weight,
                    f_meta_json
                ) VALUES (?, ?, ?, 'media',
                          'global', 'zh-CN', 'UTC', 'active', ?, ?::jsonb)
                """;
        String channelSql = """
                INSERT INTO tb_inspiration_channel (
                    f_id,
                    f_source_scope,
                    f_platform_id,
                    f_channel_key,
                    f_channel_name,
                    f_source_kind,
                    f_hotlist_enabled,
                    f_subscription_enabled,
                    f_entry_type,
                    f_is_primary_hotlist,
                    f_subscription_catalog_visible,
                    f_followable,
                    f_collect_policy,
                    f_collect_mode,
                    f_adapter_code,
                    f_auth_mode,
                    f_source_url,
                    f_source_url_hash,
                    f_home_url,
                    f_config_schema_version,
                    f_config_status,
                    f_config_hash,
                    f_config_json,
                    f_credential_profile_key,
                    f_fetch_checkpoint_json,
                    f_refresh_interval_seconds,
                    f_priority,
                    f_lifecycle_status,
                    f_compliance_status,
                    f_next_collect_time,
                    f_manual_required,
                    f_manual_required_reason,
                    f_sort_weight,
                    f_meta_json
                ) VALUES (?, 'system', ?, ?, ?, ?, ?, ?, 'executable_channel', ?,
                          true, true, ?, 'rss', 'rss_feed', 'none', ?, ?, ?,
                          'inspiration-channel-v1', 'ready', ?, ?::jsonb, 'none',
                          '{}'::jsonb, ?, ?, 'active', 'allowed',
                          (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'),
                          false, 'none', ?, ?::jsonb)
                """;
        String followSql = """
                INSERT INTO tb_inspiration_user_follow (
                    f_id,
                    f_workspace_id,
                    f_user_id,
                    f_follow_scene,
                    f_target_type,
                    f_target_id,
                    f_inspiration_type,
                    f_follow_status,
                    f_activation_plan_id,
                    f_pinned,
                    f_sort_weight
                ) VALUES (?, 1, 1, 'subscription', 'channel', ?, 'article',
                          'active', 'none', false, ?)
                """;
        List<Long> activationChannelIds = new ArrayList<>(settings.channelCount());
        List<Long> coreHotlistChannelIds =
                new ArrayList<>(settings.activationCoreHotlistCount());
        int totalChannelCount = 0;

        try (Connection connection = dataSource.getConnection();
             PreparedStatement platform = connection.prepareStatement(platformSql);
             PreparedStatement channel = connection.prepareStatement(channelSql);
             PreparedStatement follow = connection.prepareStatement(followSql)) {
            connection.setAutoCommit(false);
            for (int platformIndex = 0; platformIndex < platformCount; platformIndex++) {
                long platformId = IdWorker.getId();
                String acceptancePrefix = settings.activationMode() ? "activation" : "steady";
                String platformKey =
                        acceptancePrefix + "-" + runId + "-platform-" + platformIndex;
                platform.setLong(1, platformId);
                platform.setString(2, platformKey);
                platform.setString(
                        3,
                        settings.activationMode()
                                ? "激活验收平台 " + platformIndex
                                : "稳态平台 " + platformIndex
                );
                platform.setInt(4, platformIndex);
                platform.setString(5, "{\"runId\":\"" + runId + "\"}");
                platform.addBatch();

                for (int channelOffset = 0; channelOffset < CHANNELS_PER_PLATFORM; channelOffset++) {
                    boolean hotlist = !settings.activationMode()
                            && channelOffset < HOTLIST_CHANNELS_PER_PLATFORM;
                    boolean primary = hotlist && channelOffset == 0;
                    long channelId = addSeedChannel(
                            channel,
                            follow,
                            settings,
                            runId,
                            serverPort,
                            platformId,
                            platformKey,
                            platformIndex,
                            channelOffset,
                            hotlist,
                            primary,
                            !settings.activationMode() && !hotlist,
                            settings.activationMode()
                                    ? "activation_subscription"
                                    : hotlist ? "hotlist" : "subscription",
                            totalChannelCount
                    );
                    totalChannelCount++;
                    if (settings.activationMode()) {
                        activationChannelIds.add(channelId);
                    }
                }
                if (settings.activationMode()
                        && platformIndex < settings.activationCoreHotlistCount()) {
                    long channelId = addSeedChannel(
                            channel,
                            follow,
                            settings,
                            runId,
                            serverPort,
                            platformId,
                            platformKey,
                            platformIndex,
                            CHANNELS_PER_PLATFORM,
                            true,
                            true,
                            false,
                            "core_hotlist",
                            totalChannelCount
                    );
                    totalChannelCount++;
                    coreHotlistChannelIds.add(channelId);
                }
                if ((platformIndex + 1) % 50 == 0) {
                    platform.executeBatch();
                    channel.executeBatch();
                    follow.executeBatch();
                }
            }
            platform.executeBatch();
            channel.executeBatch();
            follow.executeBatch();
            connection.commit();
        } catch (Exception ex) {
            throw new IllegalStateException("seed business acceptance catalog failed", ex);
        }
        return new SeedResult(
                platformCount,
                totalChannelCount,
                List.copyOf(activationChannelIds),
                List.copyOf(coreHotlistChannelIds)
        );
    }

    private long addSeedChannel(
            PreparedStatement channel,
            PreparedStatement follow,
            Settings settings,
            String runId,
            int serverPort,
            long platformId,
            String platformKey,
            int platformIndex,
            int channelOffset,
            boolean hotlist,
            boolean primary,
            boolean seedFollow,
            String acceptanceRole,
            int sortWeight
    ) throws SQLException {
        long channelId = IdWorker.getId();
        String acceptancePrefix = settings.activationMode() ? "activation" : "steady";
        String channelKey = acceptancePrefix + "-" + runId + "-"
                + platformIndex + "-" + channelOffset;
        String endpoint = "http://127.0.0.1:" + serverPort
                + "/feed?channel=" + channelId
                + "&platform=" + platformIndex
                + "&offset=" + channelOffset;
        String channelName = (settings.activationMode() ? "激活验收渠道 " : "稳态渠道 ")
                + platformIndex + "-" + channelOffset;
        ObjectNode config = JsonPayloads.objectNode();
        config.put("feedUrl", endpoint);
        config.put("sourceName", channelName);
        config.put("platformKey", platformKey);
        config.put("boardKey", channelKey);
        config.put("collectionMode", hotlist ? "hot_list" : "subscription");
        config.put("sourceTimezone", "UTC");
        String configJson = JsonPayloads.toJsonString(config);
        ObjectNode meta = JsonPayloads.objectNode();
        meta.put("runId", runId);
        meta.put("acceptanceRole", acceptanceRole);

        channel.setLong(1, channelId);
        channel.setLong(2, platformId);
        channel.setString(3, channelKey);
        channel.setString(4, channelName);
        channel.setString(5, "rss");
        channel.setBoolean(6, hotlist);
        channel.setBoolean(7, true);
        channel.setBoolean(8, primary);
        channel.setString(9, hotlist ? "always" : "on_follow");
        channel.setString(10, endpoint);
        channel.setString(11, sha256(endpoint));
        channel.setString(12, endpoint);
        channel.setString(13, sha256(configJson));
        channel.setString(14, configJson);
        channel.setInt(
                15,
                hotlist && primary
                        ? 60 + Math.floorMod(platformIndex, 5) * 60
                        : refreshIntervalSeconds(platformIndex, channelOffset)
        );
        channel.setInt(16, primary ? 10 : hotlist ? 30 : 100);
        channel.setInt(17, sortWeight);
        channel.setString(18, JsonPayloads.toJsonString(meta));
        channel.addBatch();

        if (seedFollow) {
            follow.setLong(1, IdWorker.getId());
            follow.setLong(2, channelId);
            follow.setInt(3, sortWeight);
            follow.addBatch();
        }
        return channelId;
    }

    private void submitActivationPlan(
            SqlSessionFactory sessionFactory,
            HikariDataSource dataSource,
            Settings settings,
            SeedResult seedResult,
            RunMetrics metrics,
            Clock clock
    ) {
        if (seedResult.activationChannelIds().size() != settings.channelCount()) {
            throw new IllegalStateException(
                    "activation seed count mismatch: " + seedResult.activationChannelIds().size()
            );
        }
        String planId = "activation_" + settings.runId();
        WorkspaceRequestContext context = acceptanceContext(settings.runId());
        long startedNanos = System.nanoTime();
        long accepted = 0L;
        long failed = 0L;
        for (int offset = 0;
             offset < seedResult.activationChannelIds().size();
             offset += ACTIVATION_BATCH_SIZE) {
            int end = Math.min(
                    seedResult.activationChannelIds().size(),
                    offset + ACTIVATION_BATCH_SIZE
            );
            try (SqlSession session = sessionFactory.openSession(false)) {
                WorkspaceService workspaceService = activeWorkspaceService();
                InspirationFollowService followService = new InspirationFollowService(
                        session.getMapper(TbInspirationUserFollowMapper.class),
                        session.getMapper(TbInspirationPlatformMapper.class),
                        session.getMapper(TbInspirationChannelMapper.class),
                        session.getMapper(TbInspirationChannelItemMapper.class),
                        workspaceService,
                        mock(HotspotRefreshOrchestrationService.class)
                );
                followService.setClock(clock);
                InspirationActivationPlanService activationService =
                        new InspirationActivationPlanService(
                                session.getMapper(TbInspirationUserFollowMapper.class),
                                followService,
                                workspaceService,
                                clock
                        );
                InspirationActivationBatchForm form = new InspirationActivationBatchForm();
                form.setActivationPlanId(planId);
                List<InspirationActivationTargetForm> targets = new ArrayList<>(end - offset);
                for (Long channelId : seedResult.activationChannelIds().subList(offset, end)) {
                    InspirationActivationTargetForm target =
                            new InspirationActivationTargetForm();
                    target.setChannelId(channelId);
                    target.setInspirationType("article");
                    targets.add(target);
                }
                form.setTargets(targets);
                InspirationActivationBatchVO result = activationService.create(context, form);
                accepted += result.getAcceptedCount();
                failed += result.getFailedCount();
                if (result.getFailedCount() > 0) {
                    session.rollback();
                    throw new IllegalStateException(
                            "activation batch failed at offset=" + offset
                                    + ", failures=" + result.getFailures()
                    );
                }
                session.commit();
            }
        }
        metrics.activationPlanId = planId;
        metrics.activationRequestedCount = seedResult.activationChannelIds().size();
        metrics.activationAcceptedCount = accepted;
        metrics.activationFailedCount = failed;
        metrics.activationSubmissionMillis = elapsedMillis(startedNanos);
        metrics.activationWaitingCountAtSubmission = scalarLong(dataSource, """
                SELECT count(*)
                FROM tb_inspiration_channel
                WHERE f_meta_json::jsonb ->> 'acceptanceRole' = 'activation_subscription'
                  AND f_meta_json::jsonb -> 'collectionRuntime' ->> 'activationStatus'
                      = 'waiting_activation'
                  AND f_deleted = 0
                """);
    }

    private InspirationActivationProgressVO activationProgress(
            SqlSessionFactory sessionFactory,
            Settings settings,
            String planId,
            Clock clock
    ) {
        try (SqlSession session = sessionFactory.openSession(true)) {
            WorkspaceService workspaceService = activeWorkspaceService();
            InspirationActivationPlanService activationService =
                    new InspirationActivationPlanService(
                            session.getMapper(TbInspirationUserFollowMapper.class),
                            mock(InspirationFollowService.class),
                            workspaceService,
                            clock
                    );
            return activationService.progress(acceptanceContext(settings.runId()), planId);
        }
    }

    private WorkspaceService activeWorkspaceService() {
        WorkspaceService workspaceService = mock(WorkspaceService.class);
        when(workspaceService.isActiveMember(ACCEPTANCE_WORKSPACE_ID, ACCEPTANCE_USER_ID))
                .thenReturn(true);
        return workspaceService;
    }

    private WorkspaceRequestContext acceptanceContext(String runId) {
        return WorkspaceRequestContext.builder()
                .workspaceId(ACCEPTANCE_WORKSPACE_ID)
                .operatorUserId(ACCEPTANCE_USER_ID)
                .requestSource("acceptance")
                .traceId("activation:" + runId)
                .build();
    }

    private int refreshIntervalSeconds(int platformIndex, int channelOffset) {
        if (channelOffset == 0) {
            return 60 + Math.floorMod(platformIndex, 5) * 60;
        }
        if (channelOffset == 1) {
            return 300 + Math.floorMod(platformIndex, 5) * 150;
        }
        return 900 + Math.floorMod(platformIndex + channelOffset, 7) * 450;
    }

    private HttpServer startServer(ExecutorService executor, Settings settings) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ConcurrentHashMap<Long, AtomicInteger> requestCounts = new ConcurrentHashMap<>();
        server.setExecutor(executor);
        server.createContext("/feed", exchange -> serveFeed(exchange, settings, requestCounts));
        server.start();
        return server;
    }

    private void serveFeed(
            HttpExchange exchange,
            Settings settings,
            ConcurrentHashMap<Long, AtomicInteger> requestCounts
    ) throws IOException {
        long channelId = queryLong(exchange.getRequestURI().getRawQuery(), "channel");
        int requestCount = requestCounts.computeIfAbsent(
                channelId,
                ignored -> new AtomicInteger()
        ).incrementAndGet();
        if (settings.faultsEnabled()) {
            if (Math.floorMod(channelId, TRANSIENT_TIMEOUT_MODULO) == 0
                    && requestCount % 25 == 1) {
                sleep(settings.requestTimeoutMillis() + 500L);
            } else if (Math.floorMod(channelId, TRANSIENT_RATE_LIMIT_MODULO) == 0
                    && requestCount % 20 == 1) {
                byte[] body = "{\"error\":\"transient_rate_limit\"}"
                        .getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.getResponseHeaders().set("Retry-After", "1");
                exchange.sendResponseHeaders(429, body.length);
                try (var output = exchange.getResponseBody()) {
                    output.write(body);
                }
                return;
            } else if (Math.floorMod(channelId, SLOW_SOURCE_MODULO) == 0) {
                sleep(100L);
            }
        }
        int contentVersion = Math.floorMod(channelId, CONTENT_CHANGE_MODULO) == 0
                ? requestCount / CONTENT_CHANGE_EVERY_REQUESTS
                : 0;
        String etag = "\"steady-" + channelId + "-" + contentVersion + "\"";
        String ifNoneMatch = exchange.getRequestHeaders().getFirst("If-None-Match");
        exchange.getResponseHeaders().set("ETag", etag);
        exchange.getResponseHeaders().set("Cache-Control", "max-age=30");
        if (etag.equals(ifNoneMatch)) {
            exchange.sendResponseHeaders(304, -1L);
            exchange.close();
            return;
        }
        byte[] body = feedXml(channelId, contentVersion, settings.itemsPerChannel())
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/rss+xml; charset=UTF-8");
        exchange.sendResponseHeaders(200, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
        }
    }

    private String feedXml(long channelId, int contentVersion, int itemCount) {
        StringBuilder items = new StringBuilder();
        for (int item = 0; item < itemCount; item++) {
            long group = Math.floorDiv(channelId, SHARED_HOTSPOT_GROUP_SIZE);
            String title = item == 0
                    ? "AI 稳态共享热点 " + group
                    : "AI 稳态渠道热点 " + channelId + "-" + item;
            if (contentVersion > 0 && item == itemCount - 1) {
                title += " v" + contentVersion;
            }
            String externalId = "steady-" + channelId + "-" + item;
            String link = "https://steady.example/items/" + channelId + "/" + item;
            items.append("<item>")
                    .append("<guid isPermaLink=\"false\">").append(externalId).append("</guid>")
                    .append("<title>").append(title).append("</title>")
                    .append("<link>").append(link).append("</link>")
                    .append("<description><![CDATA[AI 热点稳态容量验收内容 ")
                    .append(channelId).append('-').append(item)
                    .append("，版本 ").append(contentVersion)
                    .append("]]></description>")
                    .append("<pubDate>Wed, 15 Jul 2026 00:00:00 GMT</pubDate>")
                    .append("</item>");
        }
        return """
                <?xml version="1.0" encoding="UTF-8"?>
                <rss version="2.0">
                  <channel>
                    <title>热点稳态容量验收</title>
                    <link>https://steady.example/</link>
                    <description>真实业务链路稳态容量验收 Feed</description>
                    %s
                  </channel>
                </rss>
                """.formatted(items);
    }

    private HotspotFetchClient fetchClient(Settings settings) {
        HotspotFetchProperties properties = new HotspotFetchProperties();
        properties.setMaxConnections(settings.httpMaxConnections());
        properties.setMaxConnectionsPerRoute(settings.httpMaxConnectionsPerRoute());
        properties.setConnectTimeoutMillis(2_000);
        properties.setConnectionRequestTimeoutMillis(2_000);
        properties.setResponseTimeoutMillis(settings.requestTimeoutMillis());
        properties.setRequestTimeoutMillis(settings.requestTimeoutMillis());
        properties.setDnsTimeoutMillis(1_000);
        properties.setAllowFakeIpNetwork(true);
        return new HotspotFetchClient(properties, true);
    }

    private SqlSessionFactory sqlSessionFactory(HikariDataSource dataSource) throws Exception {
        MybatisConfiguration configuration = new MybatisConfiguration(new Environment(
                "hotspot-steady-state",
                new JdbcTransactionFactory(),
                dataSource
        ));
        GlobalConfig.DbConfig dbConfig = new GlobalConfig.DbConfig()
                .setIdType(IdType.ASSIGN_ID)
                .setLogicDeleteField("deleted")
                .setLogicDeleteValue("1")
                .setLogicNotDeleteValue("0");
        GlobalConfigUtils.setGlobalConfig(
                configuration,
                new GlobalConfig()
                        .setDbConfig(dbConfig)
                        .setSqlInjector(new DefaultSqlInjector())
        );
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        configuration.addInterceptor(interceptor);
        configuration.addMapper(TbInspirationChannelMapper.class);
        configuration.addMapper(TbInspirationChannelItemMapper.class);
        configuration.addMapper(TbHotspotItemMapper.class);
        configuration.addMapper(TbInspirationCollectRecordMapper.class);
        configuration.addMapper(TbInspirationItemObservationMapper.class);
        configuration.addMapper(TbInspirationIndustryMapper.class);
        configuration.addMapper(TbInspirationIndustryRelationMapper.class);
        configuration.addMapper(TbInspirationConfigProfileMapper.class);
        configuration.addMapper(TbInspirationPlatformMapper.class);
        configuration.addMapper(TbInspirationUserFollowMapper.class);
        configuration.addMapper(TbJobMapper.class);
        for (String mapperResource : MAPPER_RESOURCES) {
            try (InputStream input = Resources.getResourceAsStream(mapperResource)) {
                new XMLMapperBuilder(
                        input,
                        configuration,
                        mapperResource,
                        configuration.getSqlFragments()
                ).parse();
            }
        }
        return new com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder().build(configuration);
    }

    private void createSchema(Settings settings, String schema) {
        try (HikariDataSource admin = adminDataSource(settings)) {
            execute(admin, "DROP SCHEMA IF EXISTS " + identifier(schema) + " CASCADE");
            execute(admin, "CREATE SCHEMA " + identifier(schema));
        }
    }

    private void dropSchema(Settings settings, String schema) {
        try (HikariDataSource admin = adminDataSource(settings)) {
            execute(admin, "DROP SCHEMA IF EXISTS " + identifier(schema) + " CASCADE");
        } catch (Exception ignored) {
            // The isolated schema name is recorded in report.json for manual cleanup.
        }
    }

    private HikariDataSource adminDataSource(Settings settings) {
        return dataSource(
                settings.databaseUrl(),
                settings.databaseUsername(),
                settings.databasePassword(),
                2,
                "hotspot-steady-admin"
        );
    }

    private HikariDataSource workloadDataSource(Settings settings, String schema) {
        return dataSource(
                withCurrentSchema(settings.databaseUrl(), schema),
                settings.databaseUsername(),
                settings.databasePassword(),
                settings.databasePoolSize(),
                "hotspot-steady-" + settings.runId()
        );
    }

    private HikariDataSource monitorDataSource(Settings settings, String schema) {
        return dataSource(
                withCurrentSchema(settings.databaseUrl(), schema),
                settings.databaseUsername(),
                settings.databasePassword(),
                2,
                "hotspot-steady-monitor-" + settings.runId()
        );
    }

    private HikariDataSource dataSource(
            String url,
            String username,
            String password,
            int poolSize,
            String poolName
    ) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(username);
        config.setPassword(password);
        config.setMaximumPoolSize(poolSize);
        config.setMinimumIdle(Math.min(4, poolSize));
        config.setConnectionTimeout(10_000L);
        config.setValidationTimeout(5_000L);
        config.setPoolName(poolName);
        return new HikariDataSource(config);
    }

    private RedissonClient redisson(Settings settings) {
        Config config = new Config();
        config.setNettyThreads(Math.max(32, settings.workerCount() / 2));
        var singleServer = config.useSingleServer()
                .setAddress(settings.redisAddress())
                .setDatabase(settings.redisDatabase())
                .setConnectionPoolSize(settings.redisConnectionPoolSize())
                .setConnectionMinimumIdleSize(
                        Math.min(32, settings.redisConnectionPoolSize())
                );
        if (!settings.redisPassword().isBlank()) {
            singleServer.setPassword(settings.redisPassword());
        }
        return Redisson.create(config);
    }

    private void executeScript(HikariDataSource dataSource, Path path) {
        try {
            String sql = Files.readString(path, StandardCharsets.UTF_8);
            try (Connection connection = dataSource.getConnection();
                 Statement statement = connection.createStatement()) {
                statement.execute(sql);
            }
        } catch (Exception ex) {
            throw new IllegalStateException("execute schema script failed: " + path, ex);
        }
    }

    private void execute(HikariDataSource dataSource, String sql) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException ex) {
            throw new IllegalStateException("SQL failed: " + sql, ex);
        }
    }

    private long scalarLong(HikariDataSource dataSource, String sql) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        } catch (SQLException ex) {
            throw new IllegalStateException("scalar SQL failed: " + sql, ex);
        }
    }

    private String scalarString(HikariDataSource dataSource, String sql) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getString(1);
        } catch (SQLException ex) {
            throw new IllegalStateException("scalar SQL failed: " + sql, ex);
        }
    }

    private long activeJobCount(HikariDataSource dataSource) {
        return scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_job "
                        + "WHERE f_type = '" + JOB_TYPE + "' "
                        + "AND f_status IN ('queued', 'running') AND f_deleted = 0"
        );
    }

    private long dueBacklog(HikariDataSource dataSource) {
        return scalarLong(
                dataSource,
                "SELECT count(*) FROM tb_inspiration_channel "
                        + "WHERE f_lifecycle_status = 'active' "
                        + "AND f_next_collect_time <= (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') "
                        + "AND f_deleted = 0"
        );
    }

    private long businessTableBytes(HikariDataSource dataSource) {
        return scalarLong(dataSource, """
                SELECT pg_total_relation_size('tb_job')
                     + pg_total_relation_size('tb_inspiration_channel')
                     + pg_total_relation_size('tb_inspiration_channel_item')
                     + pg_total_relation_size('tb_hotspot_item')
                     + pg_total_relation_size('tb_inspiration_collect_record')
                     + pg_total_relation_size('tb_inspiration_item_observation')
                     + pg_total_relation_size('tb_inspiration_industry_relation')
                """);
    }

    private long walBytes(HikariDataSource dataSource, String start, String end) {
        if (start == null || start.isBlank() || end == null || end.isBlank()) {
            return 0L;
        }
        return scalarLong(
                dataSource,
                "SELECT pg_wal_lsn_diff('" + end + "'::pg_lsn, '" + start + "'::pg_lsn)::bigint"
        );
    }

    private void writeSampleHeader(Path path) throws IOException {
        Files.writeString(
                path,
                ResourceSample.csvHeader() + System.lineSeparator(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING
        );
    }

    private void appendSample(Path path, ResourceSample sample) throws IOException {
        Files.writeString(
                path,
                sample.toCsv() + System.lineSeparator(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
        );
    }

    private void writeReport(
            Path reportFile,
            RunMetrics metrics,
            Settings settings,
            ValidationResult validation,
            String terminalReason,
            Path stopFile
    ) {
        try {
            Files.createDirectories(reportFile.getParent());
            ObjectNode report = JsonPayloads.objectNode();
            report.put("runId", metrics.runId);
            report.put("schema", metrics.schema);
            report.put("status", validation.status());
            report.put("terminalReason", terminalReason);
            report.put("startedAt", text(metrics.startedAt));
            report.put("warmupFinishedAt", text(metrics.warmupFinishedAt));
            report.put("steadyStartedAt", text(metrics.steadyStartedAt));
            report.put("drainFinishedAt", text(metrics.drainFinishedAt));
            report.put("finishedAt", text(metrics.finishedAt));
            report.put("stopFile", stopFile.toAbsolutePath().toString());
            report.put("stopRequested", Files.exists(stopFile));
            report.put("mode", settings.activationMode() ? "activation" : "steady");
            report.put("channelCount", settings.channelCount());
            report.put(
                    "activeChannelCount",
                    metrics.seedResult == null
                            ? settings.channelCount()
                            : metrics.seedResult.totalChannelCount()
            );
            report.put(
                    "platformCount",
                    metrics.seedResult == null
                            ? settings.channelCount() / CHANNELS_PER_PLATFORM
                            : metrics.seedResult.platformCount()
            );
            report.put("activationCoreHotlistCount", settings.activationCoreHotlistCount());
            report.put("durationSeconds", settings.durationSeconds());
            report.put("workerCount", settings.workerCount());
            report.put("databasePoolSize", settings.databasePoolSize());
            report.put("redisConnectionPoolSize", settings.redisConnectionPoolSize());
            report.put("maxActiveJobs", settings.maxActiveJobs());
            report.put("itemsPerChannel", settings.itemsPerChannel());
            report.put("faultsEnabled", settings.faultsEnabled());
            report.put("requireFailureRecovery", settings.requireFailureRecovery());
            report.put("keepSchema", settings.keepSchema());
            report.put("warmupCompletedChannels", metrics.warmupCompletedChannels.get());
            report.put("scheduled", metrics.scheduled.sum());
            report.put("dequeued", metrics.dequeued.sum());
            report.put("succeeded", metrics.succeeded.sum());
            report.put("failed", metrics.failed.sum());
            report.put("duplicateWakeups", metrics.duplicateWakeups.sum());
            report.put("fetched", metrics.fetched.sum());
            report.put("inserted", metrics.inserted.sum());
            report.put("updated", metrics.updated.sum());
            report.put("unchanged", metrics.unchanged.sum());
            report.put("normalized", metrics.normalized.sum());
            report.put("observations", metrics.observations.sum());
            report.put("schedulerFailures", metrics.schedulerFailures.sum());
            report.put("samplerFailures", metrics.samplerFailures.sum());
            report.put("dueBacklogAtSteadyStop", metrics.dueBacklogAtSteadyStop);
            report.put("maxDueBacklog", metrics.maxDueBacklog.get());
            report.put("maxActiveJobsObserved", metrics.maxActiveJobs.get());
            report.put("peakQueueDepth", metrics.peakQueueDepth.get());
            report.put("maxHeapUsedBytes", metrics.maxHeapUsed.get());
            report.put("maxThreadCount", metrics.maxThreadCount.get());
            report.put("maxDatabasePending", metrics.maxDatabasePending.get());
            report.put("walStart", value(metrics.walStart));
            report.put("walEnd", value(metrics.walEnd));
            report.put("walBytes", metrics.walBytes);
            report.put("tableBytes", metrics.tableBytes);
            report.set("jobLatencyMillis", percentileSummary(metrics.jobMillis));
            report.set("dueToFinishedLatencyMillis", percentileSummary(metrics.dueToFinishedMillis));
            report.set("fetchLatencyMillis", percentileSummary(metrics.fetchMillis));
            report.set("persistLatencyMillis", percentileSummary(metrics.persistMillis));
            report.set("finalFacts", finalFacts(metrics.finalFacts));
            report.set("activation", activationFacts(metrics));
            report.set("failureRecovery", failureRecoveryFacts(metrics));
            ArrayNode failures = report.putArray("validationFailures");
            validation.failures().forEach(failures::add);
            ArrayNode errors = report.putArray("recentErrors");
            metrics.errors.stream().skip(Math.max(0, metrics.errors.size() - 100L)).forEach(errors::add);
            report.put("sampleCount", metrics.samples.size());

            Path temporary = reportFile.resolveSibling(reportFile.getFileName() + ".tmp");
            Files.writeString(
                    temporary,
                    JsonPayloads.toJsonString(report),
                    StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING
            );
            Files.move(
                    temporary,
                    reportFile,
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE
            );
        } catch (Exception ignored) {
            // The CSV resource samples remain available if atomic JSON report writing fails.
        }
    }

    private ObjectNode activationFacts(RunMetrics metrics) {
        ObjectNode result = JsonPayloads.objectNode();
        if (metrics == null || !metrics.settings.activationMode()) {
            return result;
        }
        result.put("activationPlanId", value(metrics.activationPlanId));
        result.put("requestedCount", metrics.activationRequestedCount);
        result.put("acceptedCount", metrics.activationAcceptedCount);
        result.put("submissionFailedCount", metrics.activationFailedCount);
        result.put("submissionMillis", metrics.activationSubmissionMillis);
        result.put("waitingCountAtSubmission", metrics.activationWaitingCountAtSubmission);
        result.put("planFollowCount", metrics.activationPlanFollowCount);
        result.put("duplicateFollowCount", metrics.activationDuplicateFollowCount);
        result.put("firstFollowCollectRecordCount", metrics.activationFirstFollowRecordCount);
        result.put("readyChannelCount", metrics.activationReadyChannelCount);
        result.put("subscriptionFactCount", metrics.activationSubscriptionFactCount);
        result.put(
                "completedCoreHotlistCount",
                metrics.activationCompletedCoreHotlistCount
        );
        InspirationActivationProgressVO progress = metrics.activationProgress;
        if (progress != null) {
            ObjectNode progressNode = result.putObject("progress");
            progressNode.put("status", value(progress.getStatus()));
            progressNode.put("totalCount", progress.getTotalCount());
            progressNode.put("completedCount", progress.getCompletedCount());
            progressNode.put("failedCount", progress.getFailedCount());
            progressNode.put("cancelledCount", progress.getCancelledCount());
            progressNode.put("runningCount", progress.getRunningCount());
            progressNode.put("pendingCount", progress.getPendingCount());
            progressNode.put("progressPercent", progress.getProgressPercent());
            progressNode.put("finished", Boolean.TRUE.equals(progress.getFinished()));
        }
        return result;
    }

    private ObjectNode failureRecoveryFacts(RunMetrics metrics) {
        ObjectNode result = JsonPayloads.objectNode();
        if (metrics == null || !metrics.settings.requireFailureRecovery()) {
            return result;
        }
        result.put("initiallyFailedChannelCount", metrics.initiallyFailedChannelCount);
        result.put("recoveredChannelCount", metrics.recoveredChannelCount);
        result.put("latestFailedChannelCount", metrics.latestFailedChannelCount);
        return result;
    }

    private ObjectNode percentileSummary(Collection<Long> values) {
        ObjectNode result = JsonPayloads.objectNode();
        List<Long> sorted = values == null
                ? List.of()
                : values.stream().sorted(Comparator.naturalOrder()).toList();
        result.put("count", sorted.size());
        result.put("p50", percentile(sorted, 0.50D));
        result.put("p95", percentile(sorted, 0.95D));
        result.put("p99", percentile(sorted, 0.99D));
        result.put("max", sorted.isEmpty() ? 0L : sorted.getLast());
        return result;
    }

    private long percentile(List<Long> sorted, double quantile) {
        if (sorted == null || sorted.isEmpty()) {
            return 0L;
        }
        int index = Math.max(
                0,
                Math.min(sorted.size() - 1, (int) Math.ceil(sorted.size() * quantile) - 1)
        );
        return sorted.get(index);
    }

    private ObjectNode finalFacts(FinalFacts facts) {
        ObjectNode result = JsonPayloads.objectNode();
        if (facts == null) {
            return result;
        }
        result.put("activeChannels", facts.activeChannels());
        result.put("jobs", facts.jobs());
        result.put("completedJobs", facts.completedJobs());
        result.put("failedJobs", facts.failedJobs());
        result.put("successRate", facts.successRate());
        result.put("channelItems", facts.channelItems());
        result.put("hotspots", facts.hotspots());
        result.put("observations", facts.observations());
        result.put("industryRelations", facts.industryRelations());
        result.put("duplicateChannelFacts", facts.duplicateChannelFacts());
        result.put("duplicateActiveJobs", facts.duplicateActiveJobs());
        result.put("activeJobs", facts.activeJobs());
        result.put("runningCollectRecords", facts.runningCollectRecords());
        return result;
    }

    private String withCurrentSchema(String url, String schema) {
        return url + (url.contains("?") ? "&" : "?") + "currentSchema=" + schema;
    }

    private String identifier(String value) {
        String identifier = value(value);
        if (!identifier.matches("[a-z][a-z0-9_]{0,62}")) {
            throw new IllegalArgumentException("invalid PostgreSQL identifier: " + value);
        }
        return identifier;
    }

    private String sha256(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(value(value).getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private long queryLong(String query, String key) {
        if (query == null || query.isBlank()) {
            return 0L;
        }
        for (String pair : query.split("&")) {
            String[] values = pair.split("=", 2);
            if (values.length == 2 && key.equals(values[0])) {
                try {
                    return Long.parseLong(values[1]);
                } catch (NumberFormatException ignored) {
                    return 0L;
                }
            }
        }
        return 0L;
    }

    private void require(List<String> failures, boolean condition, String message) {
        if (!condition) {
            failures.add(message);
        }
    }

    private long value(Long value) {
        return value == null ? 0L : value;
    }

    private String value(String value) {
        return value == null ? "" : value;
    }

    private String text(Instant value) {
        return value == null ? "" : value.toString();
    }

    private String safeMessage(Throwable failure) {
        String message = failure == null ? "" : value(failure.getMessage()).replaceAll("\\s+", " ").trim();
        if (message.isBlank() && failure != null) {
            message = failure.getClass().getSimpleName();
        }
        return message.length() <= 500 ? message : message.substring(0, 500);
    }

    private long elapsedMillis(long startedNanos) {
        return Math.max(0L, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos));
    }

    private void sleep(long millis) {
        try {
            Thread.sleep(Math.max(1L, millis));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private void shutdown(ExecutorService executor) {
        if (executor == null) {
            return;
        }
        executor.shutdownNow();
        try {
            executor.awaitTermination(10L, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private record StartContext(
            TbInspirationChannel channel,
            TbInspirationCollectRecord run,
            String workerId
    ) {
    }

    private record SeedResult(
            int platformCount,
            int totalChannelCount,
            List<Long> activationChannelIds,
            List<Long> coreHotlistChannelIds
    ) {
    }

    private record PersistContext(HotspotPersistenceService.PersistResult result) {
    }

    private record FinalFacts(
            long activeChannels,
            long jobs,
            long completedJobs,
            long failedJobs,
            double successRate,
            long channelItems,
            long hotspots,
            long observations,
            long industryRelations,
            long duplicateChannelFacts,
            long duplicateActiveJobs,
            long activeJobs,
            long runningCollectRecords
    ) {
    }

    private record ValidationResult(String status, List<String> failures) {

        private static ValidationResult passed() {
            return new ValidationResult("PASS", List.of());
        }

        private static ValidationResult failed(List<String> failures) {
            return new ValidationResult("FAIL", List.copyOf(failures));
        }

        private static ValidationResult inProgress() {
            return new ValidationResult("RUNNING", List.of());
        }

        private boolean isPassed() {
            return failures.isEmpty() && "PASS".equals(status);
        }
    }

    private record ResourceSample(
            Instant sampledAt,
            String phase,
            long dueBacklog,
            long activeJobs,
            int queueDepth,
            long completedJobs,
            long failedJobs,
            long heapUsedBytes,
            long heapCommittedBytes,
            int threadCount,
            double processCpuLoad,
            double systemCpuLoad,
            long gcCount,
            long gcMillis,
            int databaseActive,
            int databaseIdle,
            int databasePending,
            long databaseQueryMillis,
            long redisRoundTripMillis
    ) {

        private static String csvHeader() {
            return "sampled_at,phase,due_backlog,active_jobs,queue_depth,completed_jobs,"
                    + "failed_jobs,heap_used_bytes,heap_committed_bytes,thread_count,"
                    + "process_cpu_load,system_cpu_load,gc_count,gc_millis,database_active,"
                    + "database_idle,database_pending,database_query_millis,redis_round_trip_millis";
        }

        private String toCsv() {
            return String.format(
                    Locale.ROOT,
                    "%s,%s,%d,%d,%d,%d,%d,%d,%d,%d,%.6f,%.6f,%d,%d,%d,%d,%d,%d,%d",
                    sampledAt,
                    phase,
                    dueBacklog,
                    activeJobs,
                    queueDepth,
                    completedJobs,
                    failedJobs,
                    heapUsedBytes,
                    heapCommittedBytes,
                    threadCount,
                    processCpuLoad,
                    systemCpuLoad,
                    gcCount,
                    gcMillis,
                    databaseActive,
                    databaseIdle,
                    databasePending,
                    databaseQueryMillis,
                    redisRoundTripMillis
            );
        }
    }

    private static final class RunMetrics {

        private final String runId;
        private final String schema;
        private final Settings settings;
        private final Instant startedAt = Instant.now();
        private final LongAdder scheduled = new LongAdder();
        private final LongAdder dequeued = new LongAdder();
        private final LongAdder succeeded = new LongAdder();
        private final LongAdder failed = new LongAdder();
        private final LongAdder duplicateWakeups = new LongAdder();
        private final LongAdder fetched = new LongAdder();
        private final LongAdder inserted = new LongAdder();
        private final LongAdder updated = new LongAdder();
        private final LongAdder unchanged = new LongAdder();
        private final LongAdder normalized = new LongAdder();
        private final LongAdder observations = new LongAdder();
        private final LongAdder schedulerFailures = new LongAdder();
        private final LongAdder samplerFailures = new LongAdder();
        private final AtomicLong warmupCompletedChannels = new AtomicLong();
        private final AtomicLong peakQueueDepth = new AtomicLong();
        private final AtomicLong maxDueBacklog = new AtomicLong();
        private final AtomicLong maxActiveJobs = new AtomicLong();
        private final AtomicLong maxHeapUsed = new AtomicLong();
        private final AtomicInteger maxThreadCount = new AtomicInteger();
        private final AtomicInteger maxDatabasePending = new AtomicInteger();
        private final ConcurrentLinkedQueue<Long> jobMillis = new ConcurrentLinkedQueue<>();
        private final ConcurrentLinkedQueue<Long> dueToFinishedMillis = new ConcurrentLinkedQueue<>();
        private final ConcurrentLinkedQueue<Long> fetchMillis = new ConcurrentLinkedQueue<>();
        private final ConcurrentLinkedQueue<Long> persistMillis = new ConcurrentLinkedQueue<>();
        private final ConcurrentLinkedQueue<ResourceSample> samples = new ConcurrentLinkedQueue<>();
        private final ConcurrentLinkedQueue<String> errors = new ConcurrentLinkedQueue<>();
        private volatile Instant warmupFinishedAt;
        private volatile Instant steadyStartedAt;
        private volatile Instant drainFinishedAt;
        private volatile Instant finishedAt;
        private volatile long dueBacklogAtSteadyStop;
        private volatile String walStart = "";
        private volatile String walEnd = "";
        private volatile long walBytes;
        private volatile long tableBytes;
        private volatile FinalFacts finalFacts;
        private volatile SeedResult seedResult;
        private volatile String activationPlanId = "";
        private volatile long activationRequestedCount;
        private volatile long activationAcceptedCount;
        private volatile long activationFailedCount;
        private volatile long activationSubmissionMillis;
        private volatile long activationWaitingCountAtSubmission;
        private volatile long activationPlanFollowCount;
        private volatile long activationDuplicateFollowCount;
        private volatile long activationFirstFollowRecordCount;
        private volatile long activationReadyChannelCount;
        private volatile long activationSubscriptionFactCount;
        private volatile long activationCompletedCoreHotlistCount;
        private volatile InspirationActivationProgressVO activationProgress;
        private volatile long initiallyFailedChannelCount;
        private volatile long recoveredChannelCount;
        private volatile long latestFailedChannelCount;

        private RunMetrics(String runId, String schema, Settings settings) {
            this.runId = runId;
            this.schema = schema;
            this.settings = settings;
        }
    }

    private record Settings(
            String runId,
            Path outputDirectory,
            String databaseUrl,
            String databaseUsername,
            String databasePassword,
            String redisAddress,
            String redisPassword,
            int redisDatabase,
            boolean activationMode,
            int channelCount,
            int activationCoreHotlistCount,
            long durationSeconds,
            long warmupTimeoutSeconds,
            long drainTimeoutSeconds,
            int workerCount,
            int databasePoolSize,
            int maxActiveJobs,
            int claimBatchSize,
            int itemsPerChannel,
            int httpServerThreads,
            int httpMaxConnections,
            int httpMaxConnectionsPerRoute,
            int requestTimeoutMillis,
            long sampleIntervalSeconds,
            double minimumSuccessRate,
            boolean faultsEnabled,
            boolean requireFailureRecovery,
            boolean keepSchema
    ) {

        private static Settings load(boolean activationMode) {
            String prefix = activationMode ? "hotspot.activation." : "hotspot.steady.";
            String runId = sanitizeRunId(property(
                    prefix + "runId",
                    DateTimeFormatter.ofPattern("yyyyMMddHHmmss", Locale.ROOT)
                            .withZone(ZoneOffset.UTC)
                            .format(Instant.now())
                            + UUID.randomUUID().toString().substring(0, 6)
            ));
            return new Settings(
                    runId,
                    Path.of(property(
                            prefix + "outputDir",
                            activationMode
                                    ? "target/hotspot-activation-acceptance"
                                    : "target/hotspot-steady-state"
                    )),
                    property(prefix + "db.url", "jdbc:postgresql://localhost:15432/pip_studio"),
                    property(prefix + "db.username", "pip_studio"),
                    property(prefix + "db.password", "pip_studio_dev"),
                    property(prefix + "redis.address", "redis://localhost:16379"),
                    property(prefix + "redis.password", "pip_studio_redis_dev"),
                    integerProperty(prefix + "redis.database", 14),
                    activationMode,
                    integerProperty(prefix + "channelCount", DEFAULT_CHANNEL_COUNT),
                    integerProperty(
                            prefix + "coreHotlistCount",
                            activationMode ? DEFAULT_ACTIVATION_CORE_HOTLIST_COUNT : 0
                    ),
                    longProperty(
                            prefix + "durationSeconds",
                            activationMode ? 0L : DEFAULT_DURATION_SECONDS
                    ),
                    longProperty(prefix + "warmupTimeoutSeconds", DEFAULT_WARMUP_TIMEOUT_SECONDS),
                    longProperty(prefix + "drainTimeoutSeconds", DEFAULT_DRAIN_TIMEOUT_SECONDS),
                    integerProperty(prefix + "workerCount", DEFAULT_WORKER_COUNT),
                    integerProperty(prefix + "databasePoolSize", DEFAULT_DATABASE_POOL_SIZE),
                    integerProperty(prefix + "maxActiveJobs", DEFAULT_MAX_ACTIVE_JOBS),
                    integerProperty(prefix + "claimBatchSize", DEFAULT_CLAIM_BATCH_SIZE),
                    integerProperty(prefix + "itemsPerChannel", DEFAULT_ITEMS_PER_CHANNEL),
                    integerProperty(prefix + "httpServerThreads", 32),
                    integerProperty(prefix + "httpMaxConnections", 256),
                    integerProperty(prefix + "httpMaxConnectionsPerRoute", 64),
                    integerProperty(prefix + "requestTimeoutMillis", 3_000),
                    longProperty(prefix + "sampleIntervalSeconds", DEFAULT_SAMPLE_INTERVAL_SECONDS),
                    doubleProperty(
                            prefix + "minimumSuccessRate",
                            activationMode ? 1.0D : DEFAULT_MINIMUM_SUCCESS_RATE
                    ),
                    booleanProperty(prefix + "faultsEnabled", !activationMode),
                    booleanProperty(prefix + "requireFailureRecovery", false),
                    booleanProperty(prefix + "keepSchema", false)
            );
        }

        private static String sanitizeRunId(String value) {
            String sanitized = propertyValue(value)
                    .toLowerCase(Locale.ROOT)
                    .replaceAll("[^a-z0-9]+", "");
            if (sanitized.isBlank()) {
                sanitized = UUID.randomUUID().toString().replace("-", "").substring(0, 12);
            }
            return sanitized.length() <= 24 ? sanitized : sanitized.substring(0, 24);
        }

        private static String property(String key, String defaultValue) {
            return System.getProperty(key, defaultValue);
        }

        private static int integerProperty(String key, int defaultValue) {
            try {
                return Integer.parseInt(property(key, String.valueOf(defaultValue)));
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }

        private static long longProperty(String key, long defaultValue) {
            try {
                return Long.parseLong(property(key, String.valueOf(defaultValue)));
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }

        private static double doubleProperty(String key, double defaultValue) {
            try {
                return Double.parseDouble(property(key, String.valueOf(defaultValue)));
            } catch (NumberFormatException ignored) {
                return defaultValue;
            }
        }

        private static boolean booleanProperty(String key, boolean defaultValue) {
            return Boolean.parseBoolean(property(key, String.valueOf(defaultValue)));
        }

        private int redisConnectionPoolSize() {
            return Math.max(64, workerCount + 32);
        }

        private static String propertyValue(String value) {
            return value == null ? "" : value.trim();
        }
    }
}
