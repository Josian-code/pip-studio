package com.pip.studio.module.inspiration.service.collect;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.junit.jupiter.api.Test;
import org.redisson.Redisson;
import org.redisson.api.RQueue;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Queue;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 5000/8000 渠道真实基础设施容量验收。
 *
 * <p>该测试使用隔离 PostgreSQL schema、独立 Redis key、本地 HTTP 服务和有界执行器，
 * 不启动应用服务，也不写入正式业务表。通过 {@code -Dhotspot.capacity.acceptance=true}
 * 显式执行。</p>
 */
class HotspotInfrastructureCapacityAcceptanceIT {

    /**
     * 容量验收覆盖的活跃渠道规模。
     */
    private static final int[] CHANNEL_COUNTS = {5000, 8000};
    /**
     * 并行调度扫描器数量。
     */
    private static final int SCANNER_COUNT = 4;
    /**
     * 单次调度扫描批量。
     */
    private static final int SCAN_BATCH_SIZE = 100;
    /**
     * 模拟采集工作线程数量。
     */
    private static final int WORKER_COUNT = 64;
    /**
     * 模拟上游 HTTP 服务线程数量。
     */
    private static final int HTTP_SERVER_THREADS = 32;
    /**
     * 模拟数据库连接池容量。
     */
    private static final int DATABASE_POOL_SIZE = 30;
    /**
     * 单域名允许的并发采集数量。
     */
    private static final int PER_DOMAIN_CONCURRENCY = 8;
    /**
     * 每次成功采集写入的观测记录数量。
     */
    private static final int OBSERVATIONS_PER_SUCCESS = 10;
    /**
     * 模拟单渠道失败的取模间隔。
     */
    private static final int FAILURE_MODULO = 137;

    @Test
    void realPostgresRedisHttpPipelineMeetsCapacitySlo() throws Exception {
        assertThat(Boolean.getBoolean("hotspot.capacity.acceptance"))
                .as("run with -Dhotspot.capacity.acceptance=true")
                .isTrue();

        HikariConfig hikariConfig = new HikariConfig();
        hikariConfig.setJdbcUrl(property("hotspot.capacity.db.url", "jdbc:postgresql://localhost:15432/pip_studio"));
        hikariConfig.setUsername(property("hotspot.capacity.db.username", "pip_studio"));
        hikariConfig.setPassword(property("hotspot.capacity.db.password", "pip_studio_dev"));
        hikariConfig.setMaximumPoolSize(DATABASE_POOL_SIZE);
        hikariConfig.setMinimumIdle(2);
        hikariConfig.setConnectionTimeout(10_000L);
        hikariConfig.setPoolName("hotspot-capacity-acceptance");

        Config redisConfig = new Config();
        var singleServer = redisConfig.useSingleServer()
                .setAddress(property("hotspot.capacity.redis.address", "redis://localhost:16379"))
                .setDatabase(integerProperty("hotspot.capacity.redis.database", 0));
        String redisPassword = property("hotspot.capacity.redis.password", "pip_studio_redis_dev");
        if (!redisPassword.isBlank()) {
            singleServer.setPassword(redisPassword);
        }

        try (HikariDataSource dataSource = new HikariDataSource(hikariConfig)) {
            RedissonClient redisson = Redisson.create(redisConfig);
            ExecutorService httpClientExecutor = Executors.newFixedThreadPool(WORKER_COUNT);
            ExecutorService httpServerExecutor = Executors.newFixedThreadPool(HTTP_SERVER_THREADS);
            HttpServer server = startServer(httpServerExecutor);
            try {
                HttpClient httpClient = HttpClient.newBuilder()
                        .connectTimeout(Duration.ofSeconds(2))
                        .executor(httpClientExecutor)
                        .build();
                for (int channelCount : CHANNEL_COUNTS) {
                    CapacityMetrics metrics = runScenario(
                            dataSource,
                            redisson,
                            httpClient,
                            server.getAddress().getPort(),
                            channelCount
                    );
                    System.out.println(metrics.toReportLine());
                    assertMetrics(metrics);
                }
            } finally {
                server.stop(0);
                shutdown(httpServerExecutor);
                shutdown(httpClientExecutor);
                redisson.shutdown();
            }
        }
    }

    private CapacityMetrics runScenario(
            HikariDataSource dataSource,
            RedissonClient redisson,
            HttpClient httpClient,
            int serverPort,
            int channelCount
    ) throws Exception {
        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 12).toLowerCase(Locale.ROOT);
        String schema = "hotspot_capacity_" + suffix;
        String coreQueueKey = "pip:acceptance:hotspot:capacity:" + suffix + ":core";
        String normalQueueKey = "pip:acceptance:hotspot:capacity:" + suffix + ":normal";
        RQueue<Long> coreQueue = redisson.getQueue(coreQueueKey);
        RQueue<Long> normalQueue = redisson.getQueue(normalQueueKey);
        Queue<Double> scanSqlMillis = new ConcurrentLinkedQueue<>();
        AtomicInteger peakQueueDepth = new AtomicInteger();
        long startedNanos = System.nanoTime();
        String walStart = "";
        try {
            createSchema(dataSource, schema);
            walStart = scalarString(dataSource, "SELECT pg_current_wal_lsn()::text");
            seedChannels(dataSource, schema, channelCount);

            int submitted = submitWithCompetingScanners(
                    dataSource,
                    schema,
                    coreQueue,
                    normalQueue,
                    scanSqlMillis,
                    peakQueueDepth
            );
            coreQueue.delete();
            normalQueue.delete();
            long recoveryStartedNanos = System.nanoTime();
            int recovered = recoverQueuedJobs(dataSource, schema, coreQueue, normalQueue);
            long recoveryMillis = elapsedMillis(recoveryStartedNanos);
            updatePeakQueueDepth(peakQueueDepth, coreQueue, normalQueue);
            processJobs(dataSource, schema, coreQueue, normalQueue, httpClient, serverPort, channelCount);

            String walEnd = scalarString(dataSource, "SELECT pg_current_wal_lsn()::text");
            return readMetrics(
                    dataSource,
                    schema,
                    channelCount,
                    submitted,
                    recovered,
                    recoveryMillis,
                    percentile(scanSqlMillis, 0.95D),
                    peakQueueDepth.get(),
                    elapsedMillis(startedNanos),
                    walBytes(dataSource, walStart, walEnd)
            );
        } finally {
            coreQueue.delete();
            normalQueue.delete();
            dropSchema(dataSource, schema);
        }
    }

    private void createSchema(HikariDataSource dataSource, String schema) throws SQLException {
        execute(dataSource, "CREATE SCHEMA " + schema);
        execute(dataSource, """
                CREATE TABLE %s.channel (
                    id integer PRIMARY KEY,
                    priority varchar(16) NOT NULL,
                    collect_interval_seconds integer NOT NULL,
                    due_time timestamp without time zone NOT NULL,
                    status varchar(16) NOT NULL
                );
                CREATE TABLE %s.job (
                    id bigserial PRIMARY KEY,
                    channel_id integer NOT NULL UNIQUE,
                    priority varchar(16) NOT NULL,
                    queued_time timestamp without time zone NOT NULL,
                    started_time timestamp without time zone,
                    finished_time timestamp without time zone,
                    status varchar(16) NOT NULL,
                    error_code varchar(64) NOT NULL DEFAULT ''
                );
                CREATE TABLE %s.observation (
                    job_id bigint NOT NULL,
                    item_no integer NOT NULL,
                    captured_time timestamp without time zone NOT NULL,
                    PRIMARY KEY (job_id, item_no)
                );
                """.formatted(schema, schema, schema));
    }

    private void seedChannels(HikariDataSource dataSource, String schema, int channelCount) throws SQLException {
        execute(dataSource, """
                INSERT INTO %s.channel(id, priority, collect_interval_seconds, due_time, status)
                SELECT value,
                       CASE WHEN value %% 5 = 0 THEN 'core' ELSE 'normal' END,
                       60 + ((value %% 5) * 60),
                       clock_timestamp(),
                       'due'
                FROM generate_series(1, %d) value
                """.formatted(schema, channelCount));
    }

    private int submitWithCompetingScanners(
            HikariDataSource dataSource,
            String schema,
            RQueue<Long> coreQueue,
            RQueue<Long> normalQueue,
            Queue<Double> scanSqlMillis,
            AtomicInteger peakQueueDepth
    ) throws Exception {
        ExecutorService scanners = Executors.newFixedThreadPool(SCANNER_COUNT);
        CountDownLatch start = new CountDownLatch(1);
        AtomicInteger submitted = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int scanner = 0; scanner < SCANNER_COUNT; scanner++) {
                futures.add(scanners.submit(() -> {
                    await(start);
                    while (true) {
                        List<JobRef> jobs = claimAndCreateJobs(dataSource, schema, scanSqlMillis);
                        if (jobs.isEmpty()) {
                            return;
                        }
                        jobs.forEach(job -> queue(job, coreQueue, normalQueue));
                        updatePeakQueueDepth(peakQueueDepth, coreQueue, normalQueue);
                        submitted.addAndGet(jobs.size());
                    }
                }));
            }
            start.countDown();
            for (Future<?> future : futures) {
                future.get(60, TimeUnit.SECONDS);
            }
            return submitted.get();
        } finally {
            shutdown(scanners);
        }
    }

    private List<JobRef> claimAndCreateJobs(
            HikariDataSource dataSource,
            String schema,
            Queue<Double> scanSqlMillis
    ) {
        String claimSql = """
                WITH claimed AS (
                    SELECT id
                    FROM %s.channel
                    WHERE status = 'due'
                      AND due_time <= clock_timestamp()
                    ORDER BY CASE priority WHEN 'core' THEN 0 ELSE 1 END, due_time, id
                    FOR UPDATE SKIP LOCKED
                    LIMIT %d
                )
                UPDATE %s.channel target
                SET status = 'queued'
                FROM claimed
                WHERE target.id = claimed.id
                RETURNING target.id, target.priority
                """.formatted(schema, SCAN_BATCH_SIZE, schema);
        String insertSql = """
                INSERT INTO %s.job(channel_id, priority, queued_time, status)
                VALUES (?, ?, clock_timestamp(), 'queued')
                RETURNING id
                """.formatted(schema);
        long startedNanos = System.nanoTime();
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            List<JobRef> jobs = new ArrayList<>();
            try (Statement claim = connection.createStatement();
                 ResultSet rows = claim.executeQuery(claimSql);
                 PreparedStatement insert = connection.prepareStatement(insertSql)) {
                while (rows.next()) {
                    int channelId = rows.getInt("id");
                    String priority = rows.getString("priority");
                    insert.setInt(1, channelId);
                    insert.setString(2, priority);
                    try (ResultSet created = insert.executeQuery()) {
                        created.next();
                        jobs.add(new JobRef(created.getLong(1), priority));
                    }
                }
                connection.commit();
                return jobs;
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        } catch (Exception ex) {
            throw new IllegalStateException("capacity scanner failed", ex);
        } finally {
            scanSqlMillis.add(elapsedNanosMillis(startedNanos));
        }
    }

    private int recoverQueuedJobs(
            HikariDataSource dataSource,
            String schema,
            RQueue<Long> coreQueue,
            RQueue<Long> normalQueue
    ) throws SQLException {
        String sql = "SELECT id, priority FROM " + schema + ".job WHERE status = 'queued' ORDER BY id";
        int recovered = 0;
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                queue(new JobRef(rows.getLong("id"), rows.getString("priority")), coreQueue, normalQueue);
                recovered++;
            }
        }
        return recovered;
    }

    private void processJobs(
            HikariDataSource dataSource,
            String schema,
            RQueue<Long> coreQueue,
            RQueue<Long> normalQueue,
            HttpClient httpClient,
            int serverPort,
            int channelCount
    ) throws Exception {
        ExecutorService workers = Executors.newFixedThreadPool(WORKER_COUNT);
        Semaphore domainConcurrency = new Semaphore(PER_DOMAIN_CONCURRENCY);
        AtomicInteger finished = new AtomicInteger();
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int worker = 0; worker < WORKER_COUNT; worker++) {
                futures.add(workers.submit(() -> {
                    while (finished.get() < channelCount) {
                        Long jobId = coreQueue.poll();
                        if (jobId == null) {
                            jobId = normalQueue.poll();
                        }
                        if (jobId == null) {
                            sleep();
                            continue;
                        }
                        processJob(dataSource, schema, httpClient, serverPort, jobId, domainConcurrency);
                        finished.incrementAndGet();
                    }
                }));
            }
            for (Future<?> future : futures) {
                future.get(180, TimeUnit.SECONDS);
            }
        } finally {
            shutdown(workers);
        }
    }

    private void processJob(
            HikariDataSource dataSource,
            String schema,
            HttpClient httpClient,
            int serverPort,
            long jobId,
            Semaphore domainConcurrency
    ) {
        if (!markRunning(dataSource, schema, jobId)) {
            return;
        }
        boolean acquired = false;
        try {
            domainConcurrency.acquire();
            acquired = true;
            HttpResponse<String> response = httpClient.send(
                    HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + serverPort + "/feed?job=" + jobId))
                            .timeout(Duration.ofSeconds(3))
                            .GET()
                            .build(),
                    HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8)
            );
            if (response.statusCode() != 200) {
                markFinished(dataSource, schema, jobId, "failed", "upstream_" + response.statusCode(), false);
                return;
            }
            markFinished(dataSource, schema, jobId, "success", "", true);
        } catch (Exception ex) {
            markFinished(dataSource, schema, jobId, "failed", ex.getClass().getSimpleName(), false);
        } finally {
            if (acquired) {
                domainConcurrency.release();
            }
        }
    }

    private boolean markRunning(HikariDataSource dataSource, String schema, long jobId) {
        String sql = """
                UPDATE %s.job
                SET status = 'running', started_time = clock_timestamp()
                WHERE id = ? AND status = 'queued'
                """.formatted(schema);
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, jobId);
            return statement.executeUpdate() == 1;
        } catch (SQLException ex) {
            throw new IllegalStateException("mark running failed", ex);
        }
    }

    private void markFinished(
            HikariDataSource dataSource,
            String schema,
            long jobId,
            String status,
            String errorCode,
            boolean writeObservations
    ) {
        String finishSql = """
                UPDATE %s.job
                SET status = ?, error_code = ?, finished_time = clock_timestamp()
                WHERE id = ? AND status = 'running'
                """.formatted(schema);
        String observationSql = """
                INSERT INTO %s.observation(job_id, item_no, captured_time)
                VALUES (?, ?, clock_timestamp())
                """.formatted(schema);
        try (Connection connection = dataSource.getConnection()) {
            connection.setAutoCommit(false);
            try (PreparedStatement finish = connection.prepareStatement(finishSql);
                 PreparedStatement observation = connection.prepareStatement(observationSql)) {
                if (writeObservations) {
                    for (int item = 1; item <= OBSERVATIONS_PER_SUCCESS; item++) {
                        observation.setLong(1, jobId);
                        observation.setInt(2, item);
                        observation.addBatch();
                    }
                    observation.executeBatch();
                }
                finish.setString(1, status);
                finish.setString(2, errorCode);
                finish.setLong(3, jobId);
                finish.executeUpdate();
                connection.commit();
            } catch (Exception ex) {
                connection.rollback();
                throw ex;
            }
        } catch (Exception ex) {
            throw new IllegalStateException("mark finished failed", ex);
        }
    }

    private CapacityMetrics readMetrics(
            HikariDataSource dataSource,
            String schema,
            int channelCount,
            int submitted,
            int recovered,
            long recoveryMillis,
            double scanSqlP95Millis,
            int peakQueueDepth,
            long durationMillis,
            long walBytes
    ) throws SQLException {
        long succeeded = scalarLong(dataSource, "SELECT count(*) FROM " + schema + ".job WHERE status = 'success'");
        long failed = scalarLong(dataSource, "SELECT count(*) FROM " + schema + ".job WHERE status = 'failed'");
        long duplicateJobs = scalarLong(dataSource, """
                SELECT count(*)
                FROM (
                    SELECT channel_id
                    FROM %s.job
                    GROUP BY channel_id
                    HAVING count(*) > 1
                ) duplicates
                """.formatted(schema));
        long observations = scalarLong(dataSource, "SELECT count(*) FROM " + schema + ".observation");
        String dueToQueuedSql = """
                SELECT extract(epoch FROM (job.queued_time - channel.due_time)) * 1000
                FROM %s.job job
                JOIN %s.channel channel ON channel.id = job.channel_id
                """.formatted(schema, schema);
        String coreWaitSql = """
                SELECT extract(epoch FROM (started_time - queued_time)) * 1000
                FROM %s.job
                WHERE priority = 'core'
                """.formatted(schema);
        String normalWaitSql = """
                SELECT extract(epoch FROM (started_time - queued_time)) * 1000
                FROM %s.job
                WHERE priority = 'normal'
                """.formatted(schema);
        double dueToQueuedP95 = percentile(dataSource, dueToQueuedSql, 0.95D);
        double dueToQueuedP99 = percentile(dataSource, dueToQueuedSql, 0.99D);
        double coreWaitP95 = percentile(dataSource, coreWaitSql, 0.95D);
        double coreWaitP99 = percentile(dataSource, coreWaitSql, 0.99D);
        double normalWaitP95 = percentile(dataSource, normalWaitSql, 0.95D);
        double normalWaitP99 = percentile(dataSource, normalWaitSql, 0.99D);
        long tableBytes = scalarLong(dataSource, """
                SELECT pg_total_relation_size('%s.job')
                     + pg_total_relation_size('%s.observation')
                     + pg_total_relation_size('%s.channel')
                """.formatted(schema, schema, schema));
        long deadTuples = scalarLong(dataSource, """
                SELECT coalesce(sum(n_dead_tup), 0)::bigint
                FROM pg_stat_user_tables
                WHERE schemaname = '%s'
                """.formatted(schema));
        return new CapacityMetrics(
                channelCount,
                submitted,
                recovered,
                succeeded,
                failed,
                duplicateJobs,
                observations,
                dueToQueuedP95,
                dueToQueuedP99,
                coreWaitP95,
                coreWaitP99,
                normalWaitP95,
                normalWaitP99,
                scanSqlP95Millis,
                recoveryMillis,
                peakQueueDepth,
                durationMillis,
                walBytes,
                tableBytes,
                deadTuples
        );
    }

    private void assertMetrics(CapacityMetrics metrics) {
        int expectedFailures = metrics.channelCount() / FAILURE_MODULO;
        assertThat(metrics.submitted()).isEqualTo(metrics.channelCount());
        assertThat(metrics.recovered()).isEqualTo(metrics.channelCount());
        assertThat(metrics.succeeded() + metrics.failed()).isEqualTo(metrics.channelCount());
        assertThat(metrics.failed()).isBetween((long) expectedFailures, (long) expectedFailures + 1L);
        assertThat(metrics.duplicateJobs()).isZero();
        assertThat(metrics.observations()).isEqualTo(metrics.succeeded() * OBSERVATIONS_PER_SUCCESS);
        assertThat(metrics.dueToQueuedP95Millis()).isLessThan(5_000D);
        assertThat(metrics.dueToQueuedP99Millis()).isLessThan(15_000D);
        assertThat(metrics.coreWaitP95Millis()).isLessThan(10_000D);
        assertThat(metrics.coreWaitP99Millis()).isLessThan(30_000D);
        assertThat(metrics.normalWaitP95Millis()).isLessThan(30_000D);
        assertThat(metrics.normalWaitP99Millis()).isLessThan(30_000D);
        assertThat(metrics.scanSqlP95Millis()).isLessThan(500D);
        assertThat(metrics.recoveryMillis()).isLessThan(60_000L);
        assertThat(metrics.peakQueueDepth()).isGreaterThan(0);
        assertThat(metrics.durationMillis()).isLessThan(180_000L);
        assertThat(metrics.walBytes()).isGreaterThan(0L);
        assertThat(metrics.tableBytes()).isGreaterThan(0L);
        assertThat(metrics.deadTuples()).isGreaterThanOrEqualTo(0L);
    }

    private HttpServer startServer(ExecutorService executor) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.setExecutor(executor);
        server.createContext("/feed", this::serveFeed);
        server.start();
        return server;
    }

    private void serveFeed(HttpExchange exchange) throws IOException {
        long jobId = queryLong(exchange.getRequestURI().getRawQuery(), "job");
        int status = jobId > 0 && jobId % FAILURE_MODULO == 0 ? 503 : 200;
        byte[] body = (status == 200 ? "{\"items\":[{\"title\":\"capacity\"}]}" : "{\"error\":\"simulated\"}")
                .getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, body.length);
        try (var output = exchange.getResponseBody()) {
            output.write(body);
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

    private void queue(JobRef job, RQueue<Long> coreQueue, RQueue<Long> normalQueue) {
        if ("core".equals(job.priority())) {
            coreQueue.add(job.id());
        } else {
            normalQueue.add(job.id());
        }
    }

    private void updatePeakQueueDepth(
            AtomicInteger peakQueueDepth,
            RQueue<Long> coreQueue,
            RQueue<Long> normalQueue
    ) {
        int queueDepth = coreQueue.size() + normalQueue.size();
        peakQueueDepth.accumulateAndGet(queueDepth, Math::max);
    }

    private void execute(HikariDataSource dataSource, String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private long scalarLong(HikariDataSource dataSource, String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getLong(1);
        }
    }

    private String scalarString(HikariDataSource dataSource, String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet result = statement.executeQuery(sql)) {
            result.next();
            return result.getString(1);
        }
    }

    private double percentile(HikariDataSource dataSource, String sampleSql, double quantile) throws SQLException {
        return Double.parseDouble(scalarString(dataSource, """
                SELECT coalesce(percentile_cont(%s) WITHIN GROUP (ORDER BY sample.value), 0)
                FROM (%s) sample(value)
                """.formatted(quantile, sampleSql)));
    }

    private double percentile(Queue<Double> samples, double quantile) {
        if (samples == null || samples.isEmpty()) {
            return 0D;
        }
        ArrayList<Double> sorted = new ArrayList<>(samples);
        Collections.sort(sorted);
        int index = Math.max(0, Math.min(sorted.size() - 1, (int) Math.ceil(sorted.size() * quantile) - 1));
        return sorted.get(index);
    }

    private long walBytes(HikariDataSource dataSource, String start, String end) throws SQLException {
        return scalarLong(dataSource, "SELECT pg_wal_lsn_diff('" + end + "'::pg_lsn, '" + start + "'::pg_lsn)::bigint");
    }

    private void dropSchema(HikariDataSource dataSource, String schema) {
        try {
            execute(dataSource, "DROP SCHEMA IF EXISTS " + schema + " CASCADE");
        } catch (SQLException ignored) {
            // Best-effort cleanup after an acceptance failure.
        }
    }

    private void await(CountDownLatch latch) {
        try {
            latch.await();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private void sleep() {
        try {
            Thread.sleep(2L);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(ex);
        }
    }

    private void shutdown(ExecutorService executor) {
        executor.shutdownNow();
        try {
            executor.awaitTermination(5, TimeUnit.SECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    private long elapsedMillis(long startedNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    }

    private double elapsedNanosMillis(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000D;
    }

    private String property(String key, String defaultValue) {
        return System.getProperty(key, defaultValue);
    }

    private int integerProperty(String key, int defaultValue) {
        try {
            return Integer.parseInt(property(key, String.valueOf(defaultValue)));
        } catch (NumberFormatException ignored) {
            return defaultValue;
        }
    }

    private record JobRef(long id, String priority) {
    }

    private record CapacityMetrics(
            int channelCount,
            int submitted,
            int recovered,
            long succeeded,
            long failed,
            long duplicateJobs,
            long observations,
            double dueToQueuedP95Millis,
            double dueToQueuedP99Millis,
            double coreWaitP95Millis,
            double coreWaitP99Millis,
            double normalWaitP95Millis,
            double normalWaitP99Millis,
            double scanSqlP95Millis,
            long recoveryMillis,
            int peakQueueDepth,
            long durationMillis,
            long walBytes,
            long tableBytes,
            long deadTuples
    ) {
        private String toReportLine() {
            return """
                    hotspot_capacity channels=%d submitted=%d recovered=%d success=%d failed=%d duplicates=%d observations=%d due_to_queued_p95_ms=%.2f due_to_queued_p99_ms=%.2f core_wait_p95_ms=%.2f core_wait_p99_ms=%.2f normal_wait_p95_ms=%.2f normal_wait_p99_ms=%.2f scan_sql_p95_ms=%.2f recovery_ms=%d queue_peak=%d duration_ms=%d processors=%d max_heap_mb=%d db_pool=%d workers=%d http_threads=%d per_domain_concurrency=%d wal_bytes=%d table_bytes=%d dead_tuples=%d
                    """.formatted(
                    channelCount,
                    submitted,
                    recovered,
                    succeeded,
                    failed,
                    duplicateJobs,
                    observations,
                    dueToQueuedP95Millis,
                    dueToQueuedP99Millis,
                    coreWaitP95Millis,
                    coreWaitP99Millis,
                    normalWaitP95Millis,
                    normalWaitP99Millis,
                    scanSqlP95Millis,
                    recoveryMillis,
                    peakQueueDepth,
                    durationMillis,
                    Runtime.getRuntime().availableProcessors(),
                    Runtime.getRuntime().maxMemory() / (1024L * 1024L),
                    DATABASE_POOL_SIZE,
                    WORKER_COUNT,
                    HTTP_SERVER_THREADS,
                    PER_DOMAIN_CONCURRENCY,
                    walBytes,
                    tableBytes,
                    deadTuples
            ).strip();
        }
    }
}
