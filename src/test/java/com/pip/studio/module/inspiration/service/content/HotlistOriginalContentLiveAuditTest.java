package com.pip.studio.module.inspiration.service.content;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.module.external.hotspot.HotspotContentFallbackWorkerClient;
import com.pip.studio.module.external.hotspot.HotspotReadabilityWorkerClient;
import com.pip.studio.module.external.hotspot.HotspotTextSanitizer;
import com.pip.studio.module.external.hotspot.WebArticleClient;
import com.pip.studio.module.external.hotspot.config.HotspotBrowserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.external.hotspot.config.HotspotReadabilityWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotTrafilaturaWorkerProperties;
import com.pip.studio.module.inspiration.model.dto.InspirationMediaDTO;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.BufferedWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 全量热榜渠道原文只读审计。默认跳过，显式开启后读取真实数据库，并复用生产正文抽取链路联网验证。
 */
class HotlistOriginalContentLiveAuditTest {

    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();
    private static final int RSS_SAMPLE_LIMIT = 5;
    private static final int NON_RSS_SAMPLE_LIMIT = 3;

    @Test
    void auditEveryHotlistChannelOriginalContentWhenExplicitlyEnabled() throws Exception {
        Assumptions.assumeTrue(
                Boolean.getBoolean("hotspot.originalContentAudit"),
                "set -Dhotspot.originalContentAudit=true to run the full hotlist original-content audit"
        );

        AuditConfig config = AuditConfig.fromSystemProperties();
        List<ChannelRow> channels;
        Map<Long, List<ItemRow>> items;
        try (Connection connection = DriverManager.getConnection(
                config.dbUrl(), config.dbUsername(), config.dbPassword()
        )) {
            connection.setReadOnly(true);
            channels = loadChannels(connection);
            items = loadItems(connection);
        }
        if (!config.channelKeys().isEmpty()) {
            channels = channels.stream()
                    .filter(channel -> config.channelKeys().contains(channel.channelKey()))
                    .toList();
        }

        OriginalContentExtractor extractor = extractor(config);
        InspirationMediaCodec mediaCodec = new InspirationMediaCodec();
        Map<String, Semaphore> domainPermits = new ConcurrentHashMap<>();
        ExecutorService executor = Executors.newFixedThreadPool(config.concurrency());
        List<ChannelAuditResult> results;
        try {
            results = executor.invokeAll(channels.stream()
                            .map(channel -> (java.util.concurrent.Callable<ChannelAuditResult>) () -> auditChannel(
                                    channel,
                                    items.getOrDefault(channel.id(), List.of()),
                                    extractor,
                                    mediaCodec,
                                    domainPermits
                            ))
                            .toList())
                    .stream()
                    .map(future -> {
                        try {
                            return future.get();
                        } catch (Exception ex) {
                            throw new IllegalStateException("cannot finish hotlist original-content audit", ex);
                        }
                    })
                    .sorted(Comparator.comparing(ChannelAuditResult::platformName)
                            .thenComparing(ChannelAuditResult::channelName))
                    .toList();
        } finally {
            executor.shutdown();
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                executor.shutdownNow();
            }
        }

        AuditSummary summary = writeReports(config.outputDirectory(), results);
        System.out.println("Hotlist original-content audit: " + OBJECT_MAPPER.writerWithDefaultPrettyPrinter()
                .writeValueAsString(summary));

        assertThat(results).hasSize(channels.size());
        assertThat(summary.totalChannels()).isEqualTo(channels.size());
    }

    private ChannelAuditResult auditChannel(
            ChannelRow channel,
            List<ItemRow> channelItems,
            OriginalContentExtractor extractor,
            InspirationMediaCodec mediaCodec,
            Map<String, Semaphore> domainPermits
    ) {
        Instant startedAt = Instant.now();
        if (channelItems.isEmpty()) {
            return ChannelAuditResult.noItems(channel, startedAt);
        }
        if (InspirationContentFacadePolicy.usesFeedContent(channel.sourceKind(), channel.collectMode())) {
            return auditFeedChannel(channel, channelItems, extractor, mediaCodec, domainPermits, startedAt);
        }
        return auditExtractedChannel(channel, channelItems, extractor, mediaCodec, domainPermits, startedAt);
    }

    private ChannelAuditResult auditFeedChannel(
            ChannelRow channel,
            List<ItemRow> items,
            OriginalContentExtractor extractor,
            InspirationMediaCodec mediaCodec,
            Map<String, Semaphore> domainPermits,
            Instant startedAt
    ) {
        List<ItemAuditResult> samples = new ArrayList<>();
        for (ItemRow item : items.stream().limit(RSS_SAMPLE_LIMIT).toList()) {
            ItemAuditResult persisted = persistedItem(channel, item, mediaCodec);
            samples.add(persisted.readable()
                    ? persisted
                    : extractItem(item, item.preferredUrl(), extractor, domainPermits));
        }
        long readableCount = samples.stream().filter(ItemAuditResult::readable).count();
        String status = readableCount == samples.size()
                ? "PASS"
                : readableCount > 0 ? "PARTIAL" : "UNAVAILABLE";
        return ChannelAuditResult.completed(channel, status, samples, startedAt);
    }

    private ChannelAuditResult auditExtractedChannel(
            ChannelRow channel,
            List<ItemRow> items,
            OriginalContentExtractor extractor,
            InspirationMediaCodec mediaCodec,
            Map<String, Semaphore> domainPermits,
            Instant startedAt
    ) {
        List<ItemAuditResult> attempts = new ArrayList<>();
        Set<String> attemptedUrls = new LinkedHashSet<>();
        for (ItemRow item : items.stream().limit(NON_RSS_SAMPLE_LIMIT).toList()) {
            ItemAuditResult persisted = persistedItem(channel, item, mediaCodec);
            if (persisted.readable()) {
                attempts.add(persisted);
                continue;
            }
            String sourceUrl = item.preferredUrl();
            if (sourceUrl.isBlank() || !attemptedUrls.add(sourceUrl)) {
                continue;
            }
            ItemAuditResult result = extractItem(item, sourceUrl, extractor, domainPermits);
            attempts.add(result);
        }
        long readableCount = attempts.stream().filter(ItemAuditResult::readable).count();
        String status = readableCount == attempts.size()
                ? "PASS"
                : readableCount > 0 ? "PARTIAL" : "UNAVAILABLE";
        return ChannelAuditResult.completed(
                channel,
                attempts.isEmpty() ? "UNAVAILABLE" : status,
                attempts,
                startedAt
        );
    }

    private ItemAuditResult persistedItem(
            ChannelRow channel,
            ItemRow item,
            InspirationMediaCodec mediaCodec
    ) {
        List<InspirationMediaDTO> media = mediaCodec.decode(
                item.mediaJson(), item.preferredUrl(), item.coverUrl()
        );
        boolean body = InspirationContentFacadePolicy.usesFeedContent(
                channel.sourceKind(),
                channel.collectMode()
        )
                ? InspirationContentFacadePolicy.hasFeedBody(
                item.contentBody(),
                item.contentStorageKey(),
                item.title(),
                item.summary(),
                item.metaJson()
        )
                : OriginalContentReadabilityPolicy.hasReadableContent(
                item.contentBody(),
                item.contentStorageKey(),
                item.title(),
                item.summary(),
                item.author(),
                item.metaJson()
        );
        boolean readableMedia = OriginalContentReadabilityPolicy.hasReadableMedia(
                media, item.coverUrl(), channel.inspirationType()
        );
        boolean socialText = OriginalContentReadabilityPolicy.hasReadableSocialText(
                channel.inspirationType(), item.summary(), item.title(), item.author()
        );
        boolean readable = body || readableMedia || socialText;
        return new ItemAuditResult(
                item.id(), item.title(), item.preferredUrl(), readable ? "READY" : "UNAVAILABLE",
                contentKind(body, socialText, readableMedia), "database",
                readable ? "" : "数据库未保存可信正文或主体媒体",
                body ? textLength(item.contentBody()) : socialText ? textLength(item.summary()) : 0,
                media.stream().map(InspirationMediaDTO::type).filter(value -> !value.isBlank()).distinct().toList(),
                0L
        );
    }

    private ItemAuditResult extractItem(
            ItemRow item,
            String sourceUrl,
            OriginalContentExtractor extractor,
            Map<String, Semaphore> domainPermits
    ) {
        long startedNanos = System.nanoTime();
        String domain = domain(sourceUrl);
        Semaphore permit = domainPermits.computeIfAbsent(domain, ignored -> new Semaphore(1));
        boolean acquired = false;
        try {
            acquired = permit.tryAcquire(45, TimeUnit.SECONDS);
            if (!acquired) {
                return failedItem(item, sourceUrl, "同域名审计并发等待超时", startedNanos);
            }
            OriginalContentExtractor.ExtractionResult extracted = extractor.extract(sourceUrl);
            boolean readable = "ready".equals(extracted.status());
            boolean body = !extracted.contentBody().isBlank();
            boolean media = extracted.media() != null && !extracted.media().isEmpty();
            return new ItemAuditResult(
                    item.id(), item.title(), sourceUrl, readable ? "READY" : "UNAVAILABLE",
                    contentKind(body, false, media), extracted.extractor(),
                    readable ? "" : "当前满配抽取链路未获得可信正文或主体媒体",
                    textLength(extracted.contentBody()),
                    extracted.media() == null ? List.of() : extracted.media().stream()
                            .map(value -> value.type() == null ? "" : value.type())
                            .filter(value -> !value.isBlank())
                            .distinct()
                            .toList(),
                    elapsedMillis(startedNanos)
            );
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            return failedItem(item, sourceUrl, "审计线程被中断", startedNanos);
        } catch (Exception ex) {
            return failedItem(
                    item,
                    sourceUrl,
                    ex.getClass().getSimpleName() + ": " + clean(ex.getMessage()),
                    startedNanos
            );
        } finally {
            if (acquired) {
                permit.release();
            }
        }
    }

    private ItemAuditResult failedItem(ItemRow item, String sourceUrl, String reason, long startedNanos) {
        return new ItemAuditResult(
                item.id(), item.title(), sourceUrl, "UNAVAILABLE", "none", "none", reason,
                0, List.of(), elapsedMillis(startedNanos)
        );
    }

    private static List<ChannelRow> loadChannels(Connection connection) throws Exception {
        String sql = """
                SELECT c.f_id,
                       p.f_platform_name,
                       c.f_channel_name,
                       c.f_channel_key,
                       c.f_source_kind,
                       c.f_collect_mode,
                       c.f_adapter_code,
                       c.f_recommended_inspiration_type,
                       c.f_lifecycle_status,
                       c.f_config_status,
                       c.f_compliance_status,
                       latest.f_status AS latest_status,
                       latest.f_error_code AS latest_error_code,
                       latest.f_error_message AS latest_error_message,
                       latest.f_started_time AS latest_collect_time
                FROM tb_inspiration_channel c
                JOIN tb_inspiration_platform p
                  ON p.f_id = c.f_platform_id
                 AND p.f_deleted = 0
                LEFT JOIN LATERAL (
                    SELECT r.f_status, r.f_error_code, r.f_error_message, r.f_started_time
                    FROM tb_inspiration_collect_record r
                    WHERE r.f_channel_id = c.f_id
                      AND r.f_deleted = 0
                    ORDER BY r.f_started_time DESC, r.f_id DESC
                    LIMIT 1
                ) latest ON true
                WHERE c.f_deleted = 0
                  AND c.f_hotlist_enabled = true
                ORDER BY p.f_platform_name, c.f_channel_name, c.f_id
                """;
        List<ChannelRow> result = new ArrayList<>();
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                result.add(new ChannelRow(
                        rows.getLong("f_id"),
                        clean(rows.getString("f_platform_name")),
                        clean(rows.getString("f_channel_name")),
                        clean(rows.getString("f_channel_key")),
                        clean(rows.getString("f_source_kind")),
                        clean(rows.getString("f_collect_mode")),
                        clean(rows.getString("f_adapter_code")),
                        clean(rows.getString("f_recommended_inspiration_type")),
                        clean(rows.getString("f_lifecycle_status")),
                        clean(rows.getString("f_config_status")),
                        clean(rows.getString("f_compliance_status")),
                        clean(rows.getString("latest_status")),
                        clean(rows.getString("latest_error_code")),
                        clean(rows.getString("latest_error_message")),
                        rows.getTimestamp("latest_collect_time") == null
                                ? ""
                                : rows.getTimestamp("latest_collect_time").toLocalDateTime().toString()
                ));
            }
        }
        return List.copyOf(result);
    }

    private static Map<Long, List<ItemRow>> loadItems(Connection connection) throws Exception {
        String sql = """
                WITH ranked AS (
                    SELECT i.*,
                           row_number() OVER (
                               PARTITION BY i.f_channel_id
                               ORDER BY CASE WHEN i.f_presence_status = 'active' THEN 0 ELSE 1 END,
                                        CASE WHEN i.f_current_rank_no > 0 THEN i.f_current_rank_no ELSE 2147483647 END,
                                        i.f_last_seen_time DESC,
                                        i.f_id DESC
                           ) AS rn
                    FROM tb_inspiration_channel_item i
                    JOIN tb_inspiration_channel c
                      ON c.f_id = i.f_channel_id
                     AND c.f_deleted = 0
                     AND c.f_hotlist_enabled = true
                    WHERE i.f_deleted = 0
                )
                SELECT f_id, f_channel_id, f_title, f_summary, f_author,
                       f_content_format, f_content_body, f_content_storage_key,
                       f_source_url, f_canonical_url, f_cover_source_url,
                       f_media_json::text AS f_media_json,
                       f_meta_json::text AS f_meta_json
                FROM ranked
                WHERE rn <= 5
                ORDER BY f_channel_id, rn
                """;
        Map<Long, List<ItemRow>> result = new LinkedHashMap<>();
        try (Statement statement = connection.createStatement(); ResultSet rows = statement.executeQuery(sql)) {
            while (rows.next()) {
                long channelId = rows.getLong("f_channel_id");
                result.computeIfAbsent(channelId, ignored -> new ArrayList<>()).add(new ItemRow(
                        rows.getLong("f_id"),
                        channelId,
                        clean(rows.getString("f_title")),
                        clean(rows.getString("f_summary")),
                        clean(rows.getString("f_author")),
                        clean(rows.getString("f_content_format")),
                        clean(rows.getString("f_content_body")),
                        clean(rows.getString("f_content_storage_key")),
                        clean(rows.getString("f_source_url")),
                        clean(rows.getString("f_canonical_url")),
                        clean(rows.getString("f_cover_source_url")),
                        clean(rows.getString("f_media_json")),
                        clean(rows.getString("f_meta_json"))
                ));
            }
        }
        return result.entrySet().stream().collect(Collectors.toUnmodifiableMap(
                Map.Entry::getKey,
                entry -> List.copyOf(entry.getValue())
        ));
    }

    private static OriginalContentExtractor extractor(AuditConfig config) {
        HotspotFetchProperties fetch = new HotspotFetchProperties();
        fetch.setProxyHost(config.proxyHost());
        fetch.setProxyPort(config.proxyPort());
        fetch.setAllowFakeIpNetwork(config.allowFakeIpNetwork());

        HotspotReadabilityWorkerProperties readability = new HotspotReadabilityWorkerProperties();
        readability.setEnabled(true);
        readability.setBaseUrl(config.readabilityBaseUrl());
        readability.setAuthToken(config.readabilityAuthToken());

        HotspotTrafilaturaWorkerProperties trafilatura = new HotspotTrafilaturaWorkerProperties();
        trafilatura.setEnabled(true);
        trafilatura.setBaseUrl(config.trafilaturaBaseUrl());
        trafilatura.setAuthToken(config.trafilaturaAuthToken());
        trafilatura.setAcquireTimeoutMillis(5_000);
        trafilatura.setResponseTimeoutMillis(20_000);

        HotspotBrowserWorkerProperties browser = new HotspotBrowserWorkerProperties();
        browser.setEnabled(true);
        browser.setBaseUrl(config.browserBaseUrl());
        browser.setAuthToken(config.browserAuthToken());
        browser.setAcquireTimeoutMillis(45_000);
        browser.setResponseTimeoutMillis(35_000);

        OriginalContentExtractor extractor = new OriginalContentExtractor(
                new WebArticleClient(fetch),
                new HotspotReadabilityWorkerClient(readability),
                new OriginalMediaExtractor(),
                new HotspotContentFallbackWorkerClient(trafilatura, browser)
        );
        return extractor;
    }

    private static AuditSummary writeReports(Path outputDirectory, List<ChannelAuditResult> results) throws Exception {
        Files.createDirectories(outputDirectory);
        Path jsonl = outputDirectory.resolve("hotlist-original-content-channels.jsonl");
        try (BufferedWriter writer = Files.newBufferedWriter(jsonl, StandardCharsets.UTF_8)) {
            for (ChannelAuditResult result : results) {
                writer.write(OBJECT_MAPPER.writeValueAsString(result));
                writer.newLine();
            }
        }

        Path csv = outputDirectory.resolve("hotlist-original-content-channels.csv");
        try (BufferedWriter writer = Files.newBufferedWriter(csv, StandardCharsets.UTF_8)) {
            writer.write("platform,channel,channelKey,sourceKind,collectMode,status,sampleCount,readableCount,latestCollectStatus,latestCollectError,reason");
            writer.newLine();
            for (ChannelAuditResult result : results) {
                writer.write(List.of(
                                result.platformName(), result.channelName(), result.channelKey(), result.sourceKind(),
                                result.collectMode(), result.status(), String.valueOf(result.sampleCount()),
                                String.valueOf(result.readableCount()), result.latestCollectStatus(),
                                firstNotBlank(result.latestCollectErrorMessage(), result.latestCollectErrorCode()),
                                result.primaryReason()
                        ).stream().map(HotlistOriginalContentLiveAuditTest::csv).collect(Collectors.joining(",")));
                writer.newLine();
            }
        }

        Map<String, Long> byStatus = results.stream().collect(Collectors.groupingBy(
                ChannelAuditResult::status,
                LinkedHashMap::new,
                Collectors.counting()
        ));
        Map<String, Map<String, Long>> byModeAndStatus = results.stream().collect(Collectors.groupingBy(
                ChannelAuditResult::collectMode,
                LinkedHashMap::new,
                Collectors.groupingBy(ChannelAuditResult::status, LinkedHashMap::new, Collectors.counting())
        ));
        AuditSummary summary = new AuditSummary(
                Instant.now().toString(),
                results.size(),
                results.stream().filter(ChannelAuditResult::readable).count(),
                results.stream().filter(result -> "PARTIAL".equals(result.status())).count(),
                results.stream().filter(result -> "UNAVAILABLE".equals(result.status())).count(),
                results.stream().filter(result -> "NO_ITEMS".equals(result.status())).count(),
                byStatus,
                byModeAndStatus,
                jsonl.toAbsolutePath().toString(),
                csv.toAbsolutePath().toString()
        );
        Files.writeString(
                outputDirectory.resolve("summary.json"),
                OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(summary) + System.lineSeparator(),
                StandardCharsets.UTF_8
        );
        return summary;
    }

    private static String contentKind(boolean body, boolean summary, boolean media) {
        List<String> values = new ArrayList<>();
        if (body) {
            values.add("body");
        }
        if (summary) {
            values.add("summary");
        }
        if (media) {
            values.add("media");
        }
        return values.isEmpty() ? "none" : String.join("+", values);
    }

    private static int textLength(String value) {
        return HotspotTextSanitizer.cleanHtmlText(value).length();
    }

    private static String domain(String value) {
        try {
            return clean(URI.create(clean(value)).getHost()).toLowerCase(Locale.ROOT);
        } catch (Exception ignored) {
            return "invalid-url";
        }
    }

    private static long elapsedMillis(long startedNanos) {
        return Duration.ofNanos(System.nanoTime() - startedNanos).toMillis();
    }

    private static String firstNotBlank(String... values) {
        for (String value : values) {
            if (!clean(value).isBlank()) {
                return clean(value);
            }
        }
        return "";
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }

    private static String csv(String value) {
        return "\"" + clean(value).replace("\"", "\"\"") + "\"";
    }

    private record AuditConfig(
            String dbUrl,
            String dbUsername,
            String dbPassword,
            String proxyHost,
            int proxyPort,
            boolean allowFakeIpNetwork,
            String readabilityBaseUrl,
            String readabilityAuthToken,
            String trafilaturaBaseUrl,
            String trafilaturaAuthToken,
            String browserBaseUrl,
            String browserAuthToken,
            Set<String> channelKeys,
            int concurrency,
            Path outputDirectory
    ) {
        private static AuditConfig fromSystemProperties() {
            return new AuditConfig(
                    property("hotspot.originalContentAudit.dbUrl", "jdbc:postgresql://127.0.0.1:15432/pip_studio"),
                    property("hotspot.originalContentAudit.dbUsername", "pip_studio"),
                    property("hotspot.originalContentAudit.dbPassword", "pip_studio_dev"),
                    property("hotspot.originalContentAudit.proxyHost", "127.0.0.1"),
                    intProperty("hotspot.originalContentAudit.proxyPort", 7890),
                    booleanProperty("hotspot.originalContentAudit.allowFakeIpNetwork", true),
                    property("hotspot.originalContentAudit.readabilityBaseUrl", "http://127.0.0.1:19093"),
                    property("hotspot.originalContentAudit.readabilityAuthToken", "pip-studio-readability-internal-change-me"),
                    property("hotspot.originalContentAudit.trafilaturaBaseUrl", "http://127.0.0.1:19094"),
                    property("hotspot.originalContentAudit.trafilaturaAuthToken", "pip-studio-trafilatura-internal-change-me"),
                    property("hotspot.originalContentAudit.browserBaseUrl", "http://127.0.0.1:19095"),
                    property("hotspot.originalContentAudit.browserAuthToken", "pip-studio-browser-internal-change-me"),
                    Arrays.stream(property("hotspot.originalContentAudit.channelKeys", "").split(","))
                            .map(String::trim)
                            .filter(value -> !value.isBlank())
                            .collect(Collectors.toUnmodifiableSet()),
                    Math.max(1, intProperty("hotspot.originalContentAudit.concurrency", 4)),
                    Path.of(property(
                            "hotspot.originalContentAudit.output",
                            "target/hotlist-original-content-audit"
                    )).toAbsolutePath().normalize()
            );
        }

        private static String property(String key, String fallback) {
            return System.getProperty(key, fallback).trim();
        }

        private static int intProperty(String key, int fallback) {
            try {
                return Integer.parseInt(System.getProperty(key, String.valueOf(fallback)));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }

        private static boolean booleanProperty(String key, boolean fallback) {
            return Boolean.parseBoolean(System.getProperty(key, String.valueOf(fallback)));
        }
    }

    private record ChannelRow(
            long id,
            String platformName,
            String channelName,
            String channelKey,
            String sourceKind,
            String collectMode,
            String adapterCode,
            String inspirationType,
            String lifecycleStatus,
            String configStatus,
            String complianceStatus,
            String latestCollectStatus,
            String latestCollectErrorCode,
            String latestCollectErrorMessage,
            String latestCollectTime
    ) {
    }

    private record ItemRow(
            long id,
            long channelId,
            String title,
            String summary,
            String author,
            String contentFormat,
            String contentBody,
            String contentStorageKey,
            String sourceUrl,
            String canonicalUrl,
            String coverUrl,
            String mediaJson,
            String metaJson
    ) {
        private String preferredUrl() {
            return firstNotBlank(canonicalUrl, sourceUrl);
        }
    }

    private record ItemAuditResult(
            long itemId,
            String title,
            String sourceUrl,
            String status,
            String contentKind,
            String extractor,
            String reason,
            int textLength,
            List<String> mediaTypes,
            long elapsedMillis
    ) {
        private boolean readable() {
            return "READY".equals(status);
        }
    }

    private record ChannelAuditResult(
            long channelId,
            String platformName,
            String channelName,
            String channelKey,
            String sourceKind,
            String collectMode,
            String adapterCode,
            String inspirationType,
            String lifecycleStatus,
            String configStatus,
            String complianceStatus,
            String latestCollectStatus,
            String latestCollectErrorCode,
            String latestCollectErrorMessage,
            String latestCollectTime,
            String status,
            int sampleCount,
            long readableCount,
            String primaryReason,
            long elapsedMillis,
            List<ItemAuditResult> samples
    ) {
        private static ChannelAuditResult noItems(ChannelRow channel, Instant startedAt) {
            return result(channel, "NO_ITEMS", List.of(), "数据库中没有可验证热点条目", startedAt);
        }

        private static ChannelAuditResult completed(
                ChannelRow channel,
                String status,
                List<ItemAuditResult> samples,
                Instant startedAt
        ) {
            String reason = samples.stream()
                    .filter(sample -> !sample.readable())
                    .map(ItemAuditResult::reason)
                    .filter(value -> !value.isBlank())
                    .findFirst()
                    .orElse("");
            return result(channel, status, samples, reason, startedAt);
        }

        private static ChannelAuditResult result(
                ChannelRow channel,
                String status,
                List<ItemAuditResult> samples,
                String reason,
                Instant startedAt
        ) {
            return new ChannelAuditResult(
                    channel.id(), channel.platformName(), channel.channelName(), channel.channelKey(),
                    channel.sourceKind(), channel.collectMode(), channel.adapterCode(), channel.inspirationType(),
                    channel.lifecycleStatus(), channel.configStatus(), channel.complianceStatus(),
                    channel.latestCollectStatus(), channel.latestCollectErrorCode(), channel.latestCollectErrorMessage(),
                    channel.latestCollectTime(), status, samples.size(),
                    samples.stream().filter(ItemAuditResult::readable).count(), reason,
                    Duration.between(startedAt, Instant.now()).toMillis(), List.copyOf(samples)
            );
        }

        private boolean readable() {
            return "PASS".equals(status) || "PARTIAL".equals(status);
        }
    }

    private record AuditSummary(
            String generatedAt,
            int totalChannels,
            long readableChannels,
            long partialChannels,
            long unavailableChannels,
            long noItemChannels,
            Map<String, Long> byStatus,
            Map<String, Map<String, Long>> byModeAndStatus,
            String jsonlPath,
            String csvPath
    ) {
    }
}
