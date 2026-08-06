package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import org.redisson.Redisson;
import org.redisson.api.RQueue;
import org.redisson.api.RSet;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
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

/**
 * 多实例验收专用独立 JVM 执行节点，不启动 Spring Boot。
 */
public final class HotspotMultiInstanceWorkerMain {

    /**
     * 正常节点最长运行时间。
     */
    private static final Duration NORMAL_RUN_TIMEOUT = Duration.ofSeconds(15);
    /**
     * 测试 Job 的短租约，用于快速验证实例故障恢复。
     */
    private static final int LEASE_SECONDS = 1;
    /**
     * 单实例单次最多领取的到期渠道数。
     */
    private static final int CHANNEL_CLAIM_BATCH_SIZE = 8;

    private HotspotMultiInstanceWorkerMain() {
    }

    /**
     * 独立 JVM 入口。
     *
     * @param args 运行参数
     * @throws Exception 验收基础设施异常
     */
    public static void main(String[] args) throws Exception {
        Settings settings = Settings.from(args);
        if ("late".equals(settings.mode())) {
            runLate(settings);
            return;
        }
        if ("crash".equals(settings.mode())) {
            runCrash(settings);
            return;
        }
        runNormal(settings);
    }

    private static void runLate(Settings settings) throws Exception {
        ClaimedJob claimed = claimTarget(settings, settings.targetJobId());
        require(claimed != null, "late worker failed to claim target job");
        event(settings, "late_claimed", claimed.jobId(), claimed.executionToken());
        Thread.sleep(3_500L);
        int updated = finish(settings, claimed, "late");
        event(settings, "late_finish", claimed.jobId(), "updated=" + updated);
        require(updated == 0, "late worker was not fenced");
    }

    private static void runCrash(Settings settings) throws Exception {
        ClaimedJob claimed = claimTarget(settings, settings.targetJobId());
        require(claimed != null, "crash worker failed to claim target job");
        event(settings, "crash_claimed", claimed.jobId(), claimed.executionToken());
        Runtime.getRuntime().halt(23);
    }

    private static void runNormal(Settings settings) throws Exception {
        RedissonClient redisson = redisson(settings);
        try {
            RQueue<Long> queue = redisson.getQueue(settings.queueKey());
            RSet<Long> queuedMarkers = redisson.getSet(settings.queueMarkerKey());
            event(settings, "ready", 0L, "");
            waitForStart(settings);
            Instant deadline = Instant.now().plus(NORMAL_RUN_TIMEOUT);
            Instant idleSince = null;
            while (Instant.now().isBefore(deadline)) {
                int scheduled = scheduleDueChannels(settings, queue, queuedMarkers);
                int recovered = recoverStaleJobs(settings, queue, queuedMarkers);
                int restored = restoreQueuedJobs(settings, queue, queuedMarkers);
                Long jobId = queue.poll();
                if (jobId == null) {
                    if (scheduled + recovered + restored > 0 || activeWorkExists(settings)) {
                        idleSince = null;
                        Thread.sleep(25L);
                        continue;
                    }
                    if (idleSince == null) {
                        idleSince = Instant.now();
                    }
                    if (Duration.between(idleSince, Instant.now()).toMillis() >= 500L) {
                        event(settings, "drained", 0L, "");
                        return;
                    }
                    Thread.sleep(25L);
                    continue;
                }
                queuedMarkers.remove(jobId);
                ClaimedJob claimed = claimTarget(settings, jobId);
                if (claimed == null) {
                    continue;
                }
                Thread.sleep(40L);
                int updated = finish(settings, claimed, "normal");
                if (updated == 1) {
                    event(settings, "completed", jobId, claimed.executionToken());
                }
            }
            throw new IllegalStateException("normal worker timeout");
        } finally {
            redisson.shutdown();
        }
    }

    private static int scheduleDueChannels(
            Settings settings,
            RQueue<Long> queue,
            RSet<Long> queuedMarkers
    ) throws SQLException {
        String claimSql = """
                WITH claimed AS (
                    SELECT f_id, f_channel_key
                    FROM tb_inspiration_channel channel
                    WHERE channel.f_lifecycle_status = 'active'
                      AND channel.f_entry_type = 'executable_channel'
                      AND channel.f_config_status = 'ready'
                      AND channel.f_compliance_status = 'allowed'
                      AND channel.f_collect_policy != 'manual'
                      AND channel.f_manual_required = false
                      AND channel.f_next_collect_time <= (CURRENT_TIMESTAMP AT TIME ZONE 'UTC')
                      AND channel.f_deleted = 0
                      AND NOT EXISTS (
                          SELECT 1
                          FROM tb_job job
                          WHERE job.f_type = 'hotspot_global_refresh'
                            AND job.f_status IN ('queued', 'running')
                            AND job.f_deleted = 0
                            AND (job.f_input_json::jsonb ->> 'channel_key') = channel.f_channel_key
                      )
                    ORDER BY channel.f_priority, channel.f_next_collect_time, channel.f_id
                    FOR UPDATE SKIP LOCKED
                    LIMIT ?
                )
                UPDATE tb_inspiration_channel target
                SET f_next_collect_time =
                        (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') + interval '5 minutes',
                    f_update_time = CURRENT_TIMESTAMP
                FROM claimed
                WHERE target.f_id = claimed.f_id
                RETURNING target.f_id, target.f_channel_key
                """;
        String insertSql = """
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
                VALUES (?, 0, ?, ?, 0, 'hotspot_global_refresh', 'queued', ?::text, '{}',
                        '多实例热点验收', 0, 3, ?, false)
                ON CONFLICT DO NOTHING
                RETURNING f_id
                """;
        List<Long> createdJobIds = new ArrayList<>();
        try (Connection connection = connection(settings)) {
            connection.setAutoCommit(false);
            try (PreparedStatement claim = connection.prepareStatement(claimSql);
                 PreparedStatement insert = connection.prepareStatement(insertSql)) {
                claim.setInt(1, CHANNEL_CLAIM_BATCH_SIZE);
                try (ResultSet rows = claim.executeQuery()) {
                    while (rows.next()) {
                        long channelId = rows.getLong("f_id");
                        String channelKey = rows.getString("f_channel_key");
                        long jobId = IdWorker.getId();
                        insert.setLong(1, jobId);
                        insert.setString(2, "multi:" + settings.runId() + ":" + channelId);
                        insert.setString(3, settings.instanceId());
                        insert.setString(
                                4,
                                "{\"channel_key\":\"" + channelKey + "\",\"source\":\"schedule\"}"
                        );
                        insert.setInt(5, LEASE_SECONDS);
                        try (ResultSet created = insert.executeQuery()) {
                            if (created.next()) {
                                createdJobIds.add(created.getLong(1));
                            }
                        }
                    }
                }
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
        for (Long jobId : createdJobIds) {
            enqueue(queue, queuedMarkers, jobId);
        }
        return createdJobIds.size();
    }

    private static ClaimedJob claimTarget(Settings settings, long jobId) throws SQLException {
        String token = UUID.randomUUID().toString();
        String sql = """
                UPDATE tb_job
                SET f_status = 'running',
                    f_attempts = COALESCE(f_attempts, 0) + 1,
                    f_started_at = to_char(
                        CURRENT_TIMESTAMP AT TIME ZONE 'UTC',
                        'YYYY-MM-DD"T"HH24:MI:SS"Z"'
                    ),
                    f_finished_at = NULL,
                    f_worker_id = ?,
                    f_execution_token = ?,
                    f_lease_owner = ?,
                    f_lease_expires_at = to_char(
                        (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') + (? * interval '1 second'),
                        'YYYY-MM-DD"T"HH24:MI:SS"Z"'
                    ),
                    f_lease_expire_time = to_char(
                        (CURRENT_TIMESTAMP AT TIME ZONE 'UTC') + (? * interval '1 second'),
                        'YYYY-MM-DD"T"HH24:MI:SS"Z"'
                    ),
                    f_last_heartbeat_time = to_char(
                        CURRENT_TIMESTAMP AT TIME ZONE 'UTC',
                        'YYYY-MM-DD"T"HH24:MI:SS"Z"'
                    ),
                    f_update_time = CURRENT_TIMESTAMP
                WHERE f_id = ?
                  AND f_type = 'hotspot_global_refresh'
                  AND f_status = 'queued'
                  AND f_cancel_requested = false
                  AND f_deleted = 0
                RETURNING f_id
                """;
        try (Connection connection = connection(settings);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, settings.instanceId());
            statement.setString(2, token);
            statement.setString(3, settings.instanceId());
            statement.setInt(4, LEASE_SECONDS);
            statement.setInt(5, LEASE_SECONDS);
            statement.setLong(6, jobId);
            try (ResultSet row = statement.executeQuery()) {
                return row.next() ? new ClaimedJob(jobId, token) : null;
            }
        }
    }

    private static int recoverStaleJobs(
            Settings settings,
            RQueue<Long> queue,
            RSet<Long> queuedMarkers
    ) throws SQLException {
        String sql = """
                WITH stale AS (
                    SELECT f_id, f_execution_token
                    FROM tb_job
                    WHERE f_type = 'hotspot_global_refresh'
                      AND f_status = 'running'
                      AND f_deleted = 0
                      AND COALESCE(f_lease_expire_time, f_lease_expires_at, '') <
                          to_char(
                              CURRENT_TIMESTAMP AT TIME ZONE 'UTC',
                              'YYYY-MM-DD"T"HH24:MI:SS"Z"'
                          )
                    ORDER BY f_update_time, f_id
                    FOR UPDATE SKIP LOCKED
                    LIMIT 16
                )
                UPDATE tb_job target
                SET f_status = 'queued',
                    f_worker_id = NULL,
                    f_execution_token = NULL,
                    f_lease_owner = NULL,
                    f_lease_expires_at = NULL,
                    f_lease_expire_time = NULL,
                    f_last_heartbeat_time = NULL,
                    f_message = '任务已从异常中恢复，等待重新执行',
                    f_update_time = CURRENT_TIMESTAMP
                FROM stale
                WHERE target.f_id = stale.f_id
                  AND target.f_execution_token = stale.f_execution_token
                RETURNING target.f_id
                """;
        List<Long> recovered = new ArrayList<>();
        try (Connection connection = connection(settings);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                recovered.add(rows.getLong(1));
            }
        }
        for (Long jobId : recovered) {
            enqueue(queue, queuedMarkers, jobId);
            event(settings, "recovered", jobId, "");
        }
        return recovered.size();
    }

    private static int restoreQueuedJobs(
            Settings settings,
            RQueue<Long> queue,
            RSet<Long> queuedMarkers
    ) throws SQLException {
        String sql = """
                SELECT f_id
                FROM tb_job
                WHERE f_type = 'hotspot_global_refresh'
                  AND f_status = 'queued'
                  AND f_cancel_requested = false
                  AND f_deleted = 0
                ORDER BY f_create_time, f_id
                LIMIT 100
                """;
        int restored = 0;
        try (Connection connection = connection(settings);
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                long jobId = rows.getLong(1);
                if (queuedMarkers.add(jobId)) {
                    queue.offer(jobId);
                    restored++;
                }
            }
        }
        return restored;
    }

    private static int finish(
            Settings settings,
            ClaimedJob claimed,
            String finishMode
    ) throws SQLException {
        String finishSql = """
                UPDATE tb_job
                SET f_status = 'completed',
                    f_output_json = ?,
                    f_message = '多实例热点验收完成',
                    f_finished_at = to_char(
                        CURRENT_TIMESTAMP AT TIME ZONE 'UTC',
                        'YYYY-MM-DD"T"HH24:MI:SS"Z"'
                    ),
                    f_worker_id = NULL,
                    f_lease_owner = NULL,
                    f_lease_expires_at = NULL,
                    f_lease_expire_time = NULL,
                    f_last_heartbeat_time = NULL,
                    f_update_time = CURRENT_TIMESTAMP
                WHERE f_id = ?
                  AND f_type = 'hotspot_global_refresh'
                  AND f_status = 'running'
                  AND f_worker_id = ?
                  AND f_lease_owner = ?
                  AND f_execution_token = ?
                  AND f_deleted = 0
                RETURNING f_id
                """;
        String factSql = """
                INSERT INTO hotspot_acceptance_fact (
                    f_job_id,
                    f_finish_instance,
                    f_execution_token,
                    f_finish_mode
                )
                VALUES (?, ?, ?, ?)
                ON CONFLICT DO NOTHING
                """;
        try (Connection connection = connection(settings)) {
            connection.setAutoCommit(false);
            try (PreparedStatement finish = connection.prepareStatement(finishSql);
                 PreparedStatement fact = connection.prepareStatement(factSql)) {
                finish.setString(
                        1,
                        "{\"finishInstance\":\"" + settings.instanceId() + "\"}"
                );
                finish.setLong(2, claimed.jobId());
                finish.setString(3, settings.instanceId());
                finish.setString(4, settings.instanceId());
                finish.setString(5, claimed.executionToken());
                int updated;
                try (ResultSet row = finish.executeQuery()) {
                    updated = row.next() ? 1 : 0;
                }
                if (updated == 1) {
                    fact.setLong(1, claimed.jobId());
                    fact.setString(2, settings.instanceId());
                    fact.setString(3, claimed.executionToken());
                    fact.setString(4, finishMode);
                    fact.executeUpdate();
                }
                connection.commit();
                return updated;
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        }
    }

    private static boolean activeWorkExists(Settings settings) throws SQLException {
        String sql = """
                SELECT EXISTS (
                    SELECT 1
                    FROM tb_job
                    WHERE f_type = 'hotspot_global_refresh'
                      AND f_status IN ('queued', 'running')
                      AND f_deleted = 0
                ) OR EXISTS (
                    SELECT 1
                    FROM tb_inspiration_channel
                    WHERE f_lifecycle_status = 'active'
                      AND f_entry_type = 'executable_channel'
                      AND f_config_status = 'ready'
                      AND f_compliance_status = 'allowed'
                      AND f_collect_policy != 'manual'
                      AND f_manual_required = false
                      AND f_next_collect_time <= (CURRENT_TIMESTAMP AT TIME ZONE 'UTC')
                      AND f_deleted = 0
                )
                """;
        try (Connection connection = connection(settings);
             Statement statement = connection.createStatement();
             ResultSet row = statement.executeQuery(sql)) {
            row.next();
            return row.getBoolean(1);
        }
    }

    private static void waitForStart(Settings settings) throws Exception {
        Instant deadline = Instant.now().plusSeconds(10L);
        while (Instant.now().isBefore(deadline)) {
            try (Connection connection = connection(settings);
                 Statement statement = connection.createStatement();
                 ResultSet row = statement.executeQuery(
                         "SELECT f_started FROM hotspot_acceptance_control WHERE f_id = 1"
                 )) {
                if (row.next() && row.getBoolean(1)) {
                    return;
                }
            }
            Thread.sleep(25L);
        }
        throw new IllegalStateException("start barrier timeout");
    }

    private static void event(
            Settings settings,
            String type,
            long jobId,
            String detail
    ) throws SQLException {
        String sql = """
                INSERT INTO hotspot_acceptance_event (
                    f_instance_id,
                    f_event_type,
                    f_job_id,
                    f_detail
                )
                VALUES (?, ?, ?, ?)
                """;
        try (Connection connection = connection(settings);
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, settings.instanceId());
            statement.setString(2, type);
            if (jobId <= 0L) {
                statement.setNull(3, java.sql.Types.BIGINT);
            } else {
                statement.setLong(3, jobId);
            }
            statement.setString(4, detail == null ? "" : detail);
            statement.executeUpdate();
        }
    }

    private static void enqueue(
            RQueue<Long> queue,
            RSet<Long> queuedMarkers,
            Long jobId
    ) {
        if (jobId != null && queuedMarkers.add(jobId)) {
            queue.offer(jobId);
        }
    }

    private static Connection connection(Settings settings) throws SQLException {
        return DriverManager.getConnection(
                settings.jdbcUrl(),
                settings.dbUsername(),
                settings.dbPassword()
        );
    }

    private static RedissonClient redisson(Settings settings) {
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

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException(message);
        }
    }

    private record ClaimedJob(
            long jobId,
            String executionToken
    ) {
    }

    private record Settings(
            String mode,
            String instanceId,
            String runId,
            String jdbcUrl,
            String dbUsername,
            String dbPassword,
            String redisAddress,
            String redisPassword,
            int redisDatabase,
            String queueKey,
            String queueMarkerKey,
            long targetJobId
    ) {

        private static Settings from(String[] args) {
            if (args == null || args.length < 8) {
                throw new IllegalArgumentException("invalid multi-instance worker arguments");
            }
            return new Settings(
                    args[0].toLowerCase(Locale.ROOT),
                    args[1],
                    args[2],
                    args[3],
                    System.getenv().getOrDefault(
                            "HOTSPOT_ACCEPTANCE_DB_USERNAME",
                            "pip_studio"
                    ),
                    System.getenv().getOrDefault(
                            "HOTSPOT_ACCEPTANCE_DB_PASSWORD",
                            ""
                    ),
                    args[4],
                    System.getenv().getOrDefault(
                            "HOTSPOT_ACCEPTANCE_REDIS_PASSWORD",
                            ""
                    ),
                    Integer.parseInt(args[5]),
                    args[6],
                    args[6] + ":markers",
                    Long.parseLong(args[7])
            );
        }
    }
}
