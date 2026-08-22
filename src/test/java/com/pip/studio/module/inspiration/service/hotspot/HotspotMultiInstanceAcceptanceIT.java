package com.pip.studio.module.inspiration.service.hotspot;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * 独立 JVM 热点多实例领取、故障恢复和 fencing 验收。
 *
 * <p>测试默认不进入普通 {@code mvn test}。显式设置
 * {@code -Dhotspot.multi-instance.acceptance=true} 后，父测试会启动三个正常执行 JVM、
 * 一个迟到提交 JVM 和一个故障退出 JVM。测试不启动 Spring Boot，最长五分钟。</p>
 */
class HotspotMultiInstanceAcceptanceIT {

    /**
     * 并行正常执行节点数量。
     */
    private static final int NORMAL_INSTANCE_COUNT = 3;
    /**
     * 用于验证并行领取的到期渠道数量。
     */
    private static final int CHANNEL_COUNT = 40;
    /**
     * 迟到提交场景固定 Job ID。
     */
    private static final long LATE_JOB_ID = 9_001_001L;
    /**
     * 实例故障场景固定 Job ID。
     */
    private static final long CRASH_JOB_ID = 9_001_002L;
    /**
     * 整个多实例验收的硬超时。
     */
    private static final Duration ACCEPTANCE_TIMEOUT = Duration.ofMinutes(5);

    @Test
    void independentJvmInstancesRecoverAndFenceWithoutDuplicateFacts() {
        assertThat(Boolean.getBoolean("hotspot.multi-instance.acceptance"))
                .as("run with -Dhotspot.multi-instance.acceptance=true")
                .isTrue();

        assertTimeoutPreemptively(ACCEPTANCE_TIMEOUT, this::runAcceptance);
    }

    private void runAcceptance() throws Exception {
        Settings settings = Settings.load();
        String runId = UUID.randomUUID()
                .toString()
                .replace("-", "")
                .substring(0, 12)
                .toLowerCase(Locale.ROOT);
        String schema = "hotspot_multi_" + runId;
        String workloadUrl = withCurrentSchema(settings.dbUrl(), schema);
        String queueKey = "pip:acceptance:hotspot:multi:" + runId + ":queue";
        Path outputDirectory = Path.of("target/hotspot-multi-instance", runId);
        Files.createDirectories(outputDirectory);
        List<Process> processes = new ArrayList<>();
        HikariDataSource dataSource = null;
        RedissonClient redisson = null;
        boolean passed = false;
        try {
            createSchema(settings, schema);
            dataSource = dataSource(settings, workloadUrl, "hotspot-multi-" + runId);
            initializeSchema(dataSource);
            createAcceptanceTables(dataSource);
            seedChannelsAndSpecialJobs(dataSource, runId);
            redisson = redisson(settings);
            redisson.getQueue(queueKey).delete();
            redisson.getSet(queueKey + ":markers").delete();

            Process late = startWorker(
                    settings,
                    outputDirectory,
                    "late",
                    "late-" + runId,
                    runId,
                    workloadUrl,
                    queueKey,
                    LATE_JOB_ID
            );
            Process crash = startWorker(
                    settings,
                    outputDirectory,
                    "crash",
                    "crash-" + runId,
                    runId,
                    workloadUrl,
                    queueKey,
                    CRASH_JOB_ID
            );
            processes.add(late);
            processes.add(crash);
            waitForEventCount(dataSource, "late_claimed", 1L, Duration.ofSeconds(8));
            waitForEventCount(dataSource, "crash_claimed", 1L, Duration.ofSeconds(8));

            List<Process> normalProcesses = new ArrayList<>();
            for (int index = 1; index <= NORMAL_INSTANCE_COUNT; index++) {
                Process normal = startWorker(
                        settings,
                        outputDirectory,
                        "normal",
                        "normal-" + index + "-" + runId,
                        runId,
                        workloadUrl,
                        queueKey,
                        0L
                );
                processes.add(normal);
                normalProcesses.add(normal);
            }
            waitForEventCount(
                    dataSource,
                    "ready",
                    NORMAL_INSTANCE_COUNT,
                    Duration.ofSeconds(10)
            );

            redisson.getQueue(queueKey).delete();
            redisson.getSet(queueKey + ":markers").delete();
            execute(dataSource, """
                    UPDATE hotspot_acceptance_control
                    SET f_started = true,
                        f_update_time = CURRENT_TIMESTAMP
                    WHERE f_id = 1
                    """);

            assertProcessExit(crash, 23, Duration.ofSeconds(5), outputDirectory);
            assertProcessExit(late, 0, Duration.ofSeconds(10), outputDirectory);
            for (Process process : normalProcesses) {
                assertProcessExit(process, 0, Duration.ofSeconds(20), outputDirectory);
            }

            Metrics metrics = metrics(dataSource, redisson, queueKey);
            writeReport(outputDirectory.resolve("report.json"), runId, schema, metrics);
            assertMetrics(metrics);
            passed = true;
            System.out.printf(
                    Locale.ROOT,
                    "hotspot_multi_instance_acceptance run_id=%s jobs=%d facts=%d "
                            + "finish_instances=%d recovered=%d%n",
                    runId,
                    metrics.totalJobs(),
                    metrics.factCount(),
                    metrics.finishInstances(),
                    metrics.recoveredEvents()
            );
        } finally {
            for (Process process : processes) {
                if (process != null && process.isAlive()) {
                    process.destroy();
                    if (!process.waitFor(2L, TimeUnit.SECONDS)) {
                        process.destroyForcibly();
                        process.waitFor(2L, TimeUnit.SECONDS);
                    }
                }
            }
            if (redisson != null) {
                redisson.getQueue(queueKey).delete();
                redisson.getSet(queueKey + ":markers").delete();
                redisson.shutdown();
            }
            if (dataSource != null) {
                dataSource.close();
            }
            dropSchema(settings, schema);
            if (!passed) {
                System.out.println(
                        "hotspot_multi_instance_acceptance failed; logs="
                                + outputDirectory.toAbsolutePath()
                );
            }
        }
    }

    private void initializeSchema(HikariDataSource dataSource) throws IOException {
        executeScript(dataSource, Path.of("sql/execution/01_schema.sql"));
        String inspirationSchema = Files.readString(
                Path.of("sql/inspiration/01_schema.sql"),
                StandardCharsets.UTF_8
        ).replace("gin_trgm_ops", "public.gin_trgm_ops");
        execute(dataSource, inspirationSchema);
    }

    private void createAcceptanceTables(HikariDataSource dataSource) {
        execute(dataSource, """
                CREATE TABLE hotspot_acceptance_control (
                    f_id integer PRIMARY KEY,
                    f_started boolean NOT NULL DEFAULT false,
                    f_update_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
                );
                INSERT INTO hotspot_acceptance_control(f_id, f_started)
                VALUES (1, false);

                CREATE TABLE hotspot_acceptance_event (
                    f_id bigserial PRIMARY KEY,
                    f_instance_id varchar(128) NOT NULL,
                    f_event_type varchar(64) NOT NULL,
                    f_job_id bigint,
                    f_detail text NOT NULL DEFAULT '',
                    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
                );

                CREATE TABLE hotspot_acceptance_fact (
                    f_job_id bigint PRIMARY KEY,
                    f_finish_instance varchar(128) NOT NULL,
                    f_execution_token varchar(64) NOT NULL,
                    f_finish_mode varchar(32) NOT NULL,
                    f_create_time timestamp without time zone NOT NULL DEFAULT CURRENT_TIMESTAMP
                );
                """);
    }

    private void seedChannelsAndSpecialJobs(
            HikariDataSource dataSource,
            String runId
    ) {
        execute(dataSource, """
                INSERT INTO tb_inspiration_platform (
                    f_id,
                    f_platform_key,
                    f_platform_name,
                    f_platform_type,
                    f_default_region,
                    f_default_language,
                    f_default_timezone,
                    f_lifecycle_status
                )
                VALUES (
                    1,
                    'multi-acceptance-platform',
                    '多实例验收平台',
                    'media',
                    'global',
                    'und',
                    'UTC',
                    'active'
                );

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
                    f_collect_policy,
                    f_collect_mode,
                    f_adapter_code,
                    f_auth_mode,
                    f_source_url,
                    f_source_url_hash,
                    f_home_url,
                    f_config_status,
                    f_config_hash,
                    f_config_json,
                    f_refresh_interval_seconds,
                    f_priority,
                    f_lifecycle_status,
                    f_compliance_status,
                    f_next_collect_time
                )
                SELECT
                    1000 + value,
                    'system',
                    1,
                    'multi-channel-' || value,
                    '多实例渠道 ' || value,
                    'rss',
                    true,
                    true,
                    'executable_channel',
                    'always',
                    'rss',
                    'rss',
                    'none',
                    'https://example.com/feed/' || value,
                    md5('multi-channel-' || value),
                    'https://example.com/',
                    'ready',
                    md5('multi-config-' || value),
                    jsonb_build_object(
                        'feedUrl',
                        'https://example.com/feed/' || value
                    ),
                    60,
                    20 + (value %% 10),
                    'active',
                    'allowed',
                    (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') - interval '1 second'
                FROM generate_series(1, %d) value;
                """.formatted(CHANNEL_COUNT));

        execute(dataSource, """
                INSERT INTO tb_job (
                    f_id,
                    f_workspace_id,
                    f_job_key,
                    f_trace_id,
                    f_user_id,
                    f_type,
                    f_status,
                    f_input_json,
                    f_output_json,
                    f_message,
                    f_attempts,
                    f_max_attempts,
                    f_timeout_seconds,
                    f_cancel_requested
                )
                VALUES
                    (
                        %d,
                        0,
                        'multi:%s:late',
                        'multi:%s',
                        0,
                        'hotspot_global_refresh',
                        'queued',
                        '{"channel_key":"multi-special-late","source":"acceptance"}',
                        '{}',
                        '迟到提交 fencing 验收',
                        0,
                        3,
                        1,
                        false
                    ),
                    (
                        %d,
                        0,
                        'multi:%s:crash',
                        'multi:%s',
                        0,
                        'hotspot_global_refresh',
                        'queued',
                        '{"channel_key":"multi-special-crash","source":"acceptance"}',
                        '{}',
                        '实例故障恢复验收',
                        0,
                        3,
                        1,
                        false
                    );
                """.formatted(
                LATE_JOB_ID,
                runId,
                runId,
                CRASH_JOB_ID,
                runId,
                runId
        ));
    }

    private Process startWorker(
            Settings settings,
            Path outputDirectory,
            String mode,
            String instanceId,
            String runId,
            String workloadUrl,
            String queueKey,
            long targetJobId
    ) throws IOException {
        String javaExecutable = Path.of(
                System.getProperty("java.home"),
                "bin",
                "java"
        ).toString();
        String classPath = System.getProperty("java.class.path");
        Path logFile = outputDirectory.resolve(instanceId + ".log");
        ProcessBuilder builder = new ProcessBuilder(
                javaExecutable,
                "-cp",
                classPath,
                HotspotMultiInstanceWorkerMain.class.getName(),
                mode,
                instanceId,
                runId,
                workloadUrl,
                settings.redisAddress(),
                Integer.toString(settings.redisDatabase()),
                queueKey,
                Long.toString(targetJobId)
        );
        builder.environment().put(
                "HOTSPOT_ACCEPTANCE_DB_USERNAME",
                settings.dbUsername()
        );
        builder.environment().put(
                "HOTSPOT_ACCEPTANCE_DB_PASSWORD",
                settings.dbPassword()
        );
        builder.environment().put(
                "HOTSPOT_ACCEPTANCE_REDIS_PASSWORD",
                settings.redisPassword()
        );
        builder.redirectErrorStream(true);
        builder.redirectOutput(logFile.toFile());
        return builder.start();
    }

    private void waitForEventCount(
            HikariDataSource dataSource,
            String eventType,
            long expected,
            Duration timeout
    ) throws Exception {
        Instant deadline = Instant.now().plus(timeout);
        while (Instant.now().isBefore(deadline)) {
            long count = scalarLong(
                    dataSource,
                    "SELECT count(*) FROM hotspot_acceptance_event "
                            + "WHERE f_event_type = '" + eventType + "'"
            );
            if (count >= expected) {
                return;
            }
            Thread.sleep(25L);
        }
        throw new IllegalStateException(
                "event timeout: type=" + eventType + ", expected=" + expected
        );
    }

    private void assertProcessExit(
            Process process,
            int expectedExitCode,
            Duration timeout,
            Path outputDirectory
    ) throws Exception {
        boolean exited = process.waitFor(timeout.toMillis(), TimeUnit.MILLISECONDS);
        assertThat(exited)
                .as("child process timeout; logs=" + outputDirectory.toAbsolutePath())
                .isTrue();
        assertThat(process.exitValue())
                .as("child process exit code; logs=" + outputDirectory.toAbsolutePath())
                .isEqualTo(expectedExitCode);
    }

    private Metrics metrics(
            HikariDataSource dataSource,
            RedissonClient redisson,
            String queueKey
    ) {
        return new Metrics(
                scalarLong(dataSource, "SELECT count(*) FROM tb_job"),
                scalarLong(
                        dataSource,
                        "SELECT count(*) FROM tb_job WHERE f_status = 'completed'"
                ),
                scalarLong(
                        dataSource,
                        "SELECT count(*) FROM tb_job "
                                + "WHERE f_status IN ('queued', 'running')"
                ),
                scalarLong(dataSource, "SELECT count(*) FROM hotspot_acceptance_fact"),
                scalarLong(dataSource, """
                        SELECT count(*)
                        FROM (
                            SELECT f_input_json::jsonb ->> 'channel_key'
                            FROM tb_job
                            GROUP BY f_input_json::jsonb ->> 'channel_key'
                            HAVING count(*) > 1
                        ) duplicate
                        """),
                scalarLong(
                        dataSource,
                        "SELECT count(DISTINCT f_finish_instance) "
                                + "FROM hotspot_acceptance_fact"
                ),
                scalarLong(
                        dataSource,
                        "SELECT count(DISTINCT f_trace_id) FROM tb_job "
                                + "WHERE f_input_json::jsonb ->> 'channel_key' "
                                + "LIKE 'multi-channel-%'"
                ),
                scalarLong(
                        dataSource,
                        "SELECT count(*) FROM hotspot_acceptance_event "
                                + "WHERE f_event_type = 'recovered'"
                ),
                scalarLong(
                        dataSource,
                        "SELECT count(*) FROM hotspot_acceptance_event "
                                + "WHERE f_event_type = 'late_finish' "
                                + "AND f_detail = 'updated=0'"
                ),
                scalarLong(
                        dataSource,
                        "SELECT f_attempts FROM tb_job WHERE f_id = " + LATE_JOB_ID
                ),
                scalarLong(
                        dataSource,
                        "SELECT f_attempts FROM tb_job WHERE f_id = " + CRASH_JOB_ID
                ),
                redisson.getQueue(queueKey).size(),
                redisson.getSet(queueKey + ":markers").size()
        );
    }

    private void assertMetrics(Metrics metrics) {
        long expectedJobs = CHANNEL_COUNT + 2L;
        assertThat(metrics.totalJobs()).isEqualTo(expectedJobs);
        assertThat(metrics.completedJobs()).isEqualTo(expectedJobs);
        assertThat(metrics.activeJobs()).isZero();
        assertThat(metrics.factCount()).isEqualTo(expectedJobs);
        assertThat(metrics.duplicateChannelJobs()).isZero();
        assertThat(metrics.finishInstances()).isGreaterThanOrEqualTo(2L);
        assertThat(metrics.schedulingInstances()).isGreaterThanOrEqualTo(2L);
        assertThat(metrics.recoveredEvents()).isGreaterThanOrEqualTo(2L);
        assertThat(metrics.fencedLateFinishes()).isEqualTo(1L);
        assertThat(metrics.lateAttempts()).isEqualTo(2L);
        assertThat(metrics.crashAttempts()).isEqualTo(2L);
        assertThat(metrics.queueSize()).isZero();
        assertThat(metrics.queueMarkerSize()).isZero();
    }

    private void writeReport(
            Path reportFile,
            String runId,
            String schema,
            Metrics metrics
    ) throws IOException {
        ObjectNode report = JsonPayloads.objectNode();
        report.put("generatedAt", Instant.now().toString());
        report.put("passed", true);
        report.put("runId", runId);
        report.put("schema", schema);
        report.put("hardTimeoutSeconds", ACCEPTANCE_TIMEOUT.toSeconds());
        report.put("normalInstanceCount", NORMAL_INSTANCE_COUNT);
        report.put("channelCount", CHANNEL_COUNT);
        report.put("totalJobs", metrics.totalJobs());
        report.put("completedJobs", metrics.completedJobs());
        report.put("activeJobs", metrics.activeJobs());
        report.put("factCount", metrics.factCount());
        report.put("duplicateChannelJobs", metrics.duplicateChannelJobs());
        report.put("finishInstances", metrics.finishInstances());
        report.put("schedulingInstances", metrics.schedulingInstances());
        report.put("recoveredEvents", metrics.recoveredEvents());
        report.put("fencedLateFinishes", metrics.fencedLateFinishes());
        report.put("lateAttempts", metrics.lateAttempts());
        report.put("crashAttempts", metrics.crashAttempts());
        report.put("queueSize", metrics.queueSize());
        report.put("queueMarkerSize", metrics.queueMarkerSize());
        ArrayNode covered = report.putArray("covered");
        covered.add("independent_jvm_parallel_claim");
        covered.add("skip_locked_single_effective_execution");
        covered.add("lease_expiry_recovery");
        covered.add("late_commit_fencing");
        covered.add("redis_queue_fact_recovery");
        covered.add("idempotent_fact_commit");
        Files.writeString(
                reportFile,
                JsonPayloads.toJsonString(report),
                StandardCharsets.UTF_8
        );
    }

    private HikariDataSource dataSource(
            Settings settings,
            String workloadUrl,
            String poolName
    ) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(workloadUrl);
        config.setUsername(settings.dbUsername());
        config.setPassword(settings.dbPassword());
        config.setMaximumPoolSize(8);
        config.setMinimumIdle(1);
        config.setConnectionTimeout(5_000L);
        config.setPoolName(poolName);
        return new HikariDataSource(config);
    }

    private RedissonClient redisson(Settings settings) {
        Config config = new Config();
        var server = config.useSingleServer()
                .setAddress(settings.redisAddress())
                .setDatabase(settings.redisDatabase())
                .setConnectionPoolSize(8)
                .setConnectionMinimumIdleSize(1);
        if (!settings.redisPassword().isBlank()) {
            server.setPassword(settings.redisPassword());
        }
        return Redisson.create(config);
    }

    private void createSchema(Settings settings, String schema) throws SQLException {
        try (Connection connection = DriverManager.getConnection(
                settings.dbUrl(),
                settings.dbUsername(),
                settings.dbPassword()
        );
             Statement statement = connection.createStatement()) {
            statement.execute("CREATE SCHEMA " + schema);
        }
    }

    private void dropSchema(Settings settings, String schema) {
        try (Connection connection = DriverManager.getConnection(
                settings.dbUrl(),
                settings.dbUsername(),
                settings.dbPassword()
        );
             Statement statement = connection.createStatement()) {
            statement.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        } catch (SQLException ex) {
            throw new IllegalStateException("drop acceptance schema failed: " + schema, ex);
        }
    }

    private void executeScript(
            HikariDataSource dataSource,
            Path path
    ) throws IOException {
        execute(dataSource, Files.readString(path, StandardCharsets.UTF_8));
    }

    private void execute(HikariDataSource dataSource, String sql) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        } catch (SQLException ex) {
            throw new IllegalStateException("acceptance SQL failed", ex);
        }
    }

    private long scalarLong(HikariDataSource dataSource, String sql) {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        } catch (SQLException ex) {
            throw new IllegalStateException("acceptance scalar SQL failed: " + sql, ex);
        }
    }

    private String withCurrentSchema(String dbUrl, String schema) {
        return dbUrl + (dbUrl.contains("?") ? "&" : "?") + "currentSchema=" + schema;
    }

    private record Metrics(
            long totalJobs,
            long completedJobs,
            long activeJobs,
            long factCount,
            long duplicateChannelJobs,
            long finishInstances,
            long schedulingInstances,
            long recoveredEvents,
            long fencedLateFinishes,
            long lateAttempts,
            long crashAttempts,
            long queueSize,
            long queueMarkerSize
    ) {
    }

    private record Settings(
            String dbUrl,
            String dbUsername,
            String dbPassword,
            String redisAddress,
            String redisPassword,
            int redisDatabase
    ) {

        private static Settings load() {
            return new Settings(
                    property(
                            "hotspot.multi-instance.db.url",
                            "jdbc:postgresql://localhost:15432/pip_studio"
                    ),
                    property("hotspot.multi-instance.db.username", "pip_studio"),
                    property(
                            "hotspot.multi-instance.db.password",
                            "pip_studio_dev"
                    ),
                    property(
                            "hotspot.multi-instance.redis.address",
                            "redis://localhost:16379"
                    ),
                    property(
                            "hotspot.multi-instance.redis.password",
                            "pip_studio_redis_dev"
                    ),
                    integerProperty("hotspot.multi-instance.redis.database", 0)
            );
        }

        private static String property(String key, String fallback) {
            return JsonPayloads.blankDefault(System.getProperty(key), fallback);
        }

        private static int integerProperty(String key, int fallback) {
            try {
                return Integer.parseInt(System.getProperty(key, Integer.toString(fallback)));
            } catch (NumberFormatException ex) {
                return fallback;
            }
        }
    }
}
