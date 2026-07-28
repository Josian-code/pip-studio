package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.threadpool.ThreadPoolConfig;
import com.pip.studio.module.external.hotspot.HotspotFeedParserWorker.WorkerParseRequest;
import com.pip.studio.module.external.hotspot.HotspotFeedParserWorker.WorkerParseResult;
import com.pip.studio.module.external.hotspot.config.HotspotFeedParserWorkerProperties;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Test;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

/**
 * 真实公开 Feed 的双引擎影子、灰度和回滚验收。
 *
 * <p>该测试默认不进入普通 {@code mvn test}。显式设置
 * {@code -Dhotspot.feedparser.acceptance=true} 后，测试会使用项目统一 HTTP Runtime
 * 获取公开 Feed，并调用真实 feedparser Worker。单次验收硬超时为五分钟。</p>
 */
class HotspotFeedParserProductionAcceptanceIT {

    /**
     * 默认用于灰度验收的低风险公开 Feed。
     */
    private static final List<String> DEFAULT_FEED_URLS = List.of(
            "https://github.com/openai/openai-java/releases.atom",
            "https://spring.io/blog.atom"
    );
    /**
     * 单次解析最多读取的条目数。
     */
    private static final int ITEM_LIMIT = 20;
    /**
     * 整个真实渠道验收的硬超时。
     */
    private static final Duration ACCEPTANCE_TIMEOUT = Duration.ofMinutes(5);

    @Test
    void realFeedSupportsShadowPromotionAndRollback() {
        assertThat(Boolean.getBoolean("hotspot.feedparser.acceptance"))
                .as("run with -Dhotspot.feedparser.acceptance=true")
                .isTrue();

        assertTimeoutPreemptively(ACCEPTANCE_TIMEOUT, this::runAcceptance);
    }

    private void runAcceptance() throws Exception {
        HotspotFeedParserWorker realWorker = worker();
        List<ObjectNode> attempts = new ArrayList<>();
        AcceptanceCandidate accepted = null;
        for (String feedUrl : feedUrls()) {
            ObjectNode attempt = JsonPayloads.objectNode();
            attempt.put("feedUrl", feedUrl);
            try {
                FetchOutcome shadow = fetch(
                        feedUrl,
                        "rome",
                        "feedparser",
                        "feedparser",
                        realWorker
                );
                attempt.set("shadowDiagnostic", shadow.feedParserDiagnostic());
                attempt.put("shadowItemCount", shadow.result().items().size());
                if (!shadow.shadow().path("candidateReady").asBoolean(false)) {
                    attempt.put("accepted", false);
                    attempt.put("reason", "candidate_not_ready");
                    attempts.add(attempt);
                    continue;
                }

                FetchOutcome promoted = fetch(
                        feedUrl,
                        "feedparser",
                        "rome",
                        "rome",
                        realWorker
                );
                assertThat(promoted.feedParserDiagnostic().path("selectedEngine").asText())
                        .isEqualTo("feedparser");
                assertThat(promoted.shadow().path("candidateReady").asBoolean()).isTrue();
                assertThat(promoted.shadow().path("rollbackRecommended").asBoolean()).isFalse();
                assertThat(stableIdentities(promoted.result().items()))
                        .isEqualTo(stableIdentities(shadow.result().items()));

                FetchOutcome forcedDifference = fetch(
                        feedUrl,
                        "feedparser",
                        "rome",
                        "rome",
                        new DivergentWorker(realWorker)
                );
                assertThat(forcedDifference.shadow().path("rollbackRecommended").asBoolean())
                        .isTrue();
                assertThat(forcedDifference.shadow()
                        .path("difference")
                        .path("severeDifferenceCount")
                        .asInt()).isPositive();

                FetchOutcome rolledBack = fetch(
                        feedUrl,
                        "rome",
                        "none",
                        "none",
                        realWorker
                );
                assertThat(rolledBack.feedParserDiagnostic().path("selectedEngine").asText())
                        .isEqualTo("rome");
                assertThat(stableIdentities(rolledBack.result().items()))
                        .isEqualTo(stableIdentities(shadow.result().items()));

                attempt.put("accepted", true);
                attempt.set("promotionDiagnostic", promoted.feedParserDiagnostic());
                attempt.set("forcedRollbackDiagnostic", forcedDifference.feedParserDiagnostic());
                attempt.set("rollbackDiagnostic", rolledBack.feedParserDiagnostic());
                attempts.add(attempt);
                accepted = new AcceptanceCandidate(
                        feedUrl,
                        shadow.result().items().size(),
                        promoted.result().items().size()
                );
                break;
            } catch (RuntimeException ex) {
                attempt.put("accepted", false);
                attempt.put("reason", ex.getClass().getSimpleName());
                attempt.put("message", limited(ex.getMessage()));
                attempts.add(attempt);
            }
        }

        writeReport(attempts, accepted);
        assertThat(accepted)
                .as("at least one low-risk real Feed must pass shadow, promotion and rollback acceptance")
                .isNotNull();
        System.out.printf(
                Locale.ROOT,
                "hotspot_feedparser_acceptance feed=%s rome_items=%d feedparser_items=%d%n",
                accepted.feedUrl(),
                accepted.romeItemCount(),
                accepted.feedparserItemCount()
        );
    }

    private FetchOutcome fetch(
            String feedUrl,
            String primary,
            String fallback,
            String shadow,
            HotspotFeedParserWorker worker
    ) {
        HotspotFetchProperties fetchProperties = fetchProperties();
        HotspotFeedParserWorkerProperties workerProperties = workerProperties();
        HotspotFeedParsingClient parsingClient = new HotspotFeedParsingClient(
                worker,
                workerProperties.isLegacyEmergencyFallbackEnabled()
        );
        ThreadPoolTaskScheduler scheduler = ThreadPoolConfig.createHotspotHttpTimeoutScheduler();
        HotspotFetchClient fetchClient = new HotspotFetchClient(
                fetchProperties,
                null,
                new HotspotChannelPlanCompiler(),
                parsingClient,
                scheduler
        );
        try {
            HotspotFetchResult result = fetchClient.fetchFeed(
                    channel(feedUrl, primary, fallback, shadow),
                    ITEM_LIMIT
            );
            assertThat(result.statusCode()).isBetween(200, 299);
            assertThat(result.items()).isNotEmpty();
            JsonNode feedParserDiagnostic = JsonPayloads.parseJson(result.diagnosticJson())
                    .path("feedParser");
            assertThat(feedParserDiagnostic.isObject()).isTrue();
            return new FetchOutcome(
                    result,
                    feedParserDiagnostic,
                    feedParserDiagnostic.path("shadow")
            );
        } finally {
            fetchClient.closeHttpRuntime();
        }
    }

    private HotspotFeedParserWorker worker() {
        HotspotFeedParserWorkerClient worker = new HotspotFeedParserWorkerClient(workerProperties());
        assertThat(worker.available()).as("feedparser Worker configuration").isTrue();
        return worker;
    }

    private HotspotFetchProperties fetchProperties() {
        HotspotFetchProperties properties = new HotspotFetchProperties();
        properties.setProxyHost(property("hotspot.feedparser.acceptance.proxyHost", ""));
        properties.setProxyPort(integerProperty("hotspot.feedparser.acceptance.proxyPort", 0));
        properties.setAllowFakeIpNetwork(booleanProperty(
                "hotspot.feedparser.acceptance.allowFakeIpNetwork",
                true
        ));
        properties.setConnectTimeoutMillis(5_000);
        properties.setConnectionRequestTimeoutMillis(2_000);
        properties.setResponseTimeoutMillis(12_000);
        properties.setRequestTimeoutMillis(15_000);
        return properties;
    }

    private HotspotFeedParserWorkerProperties workerProperties() {
        HotspotFeedParserWorkerProperties properties = new HotspotFeedParserWorkerProperties();
        properties.setEnabled(true);
        properties.setBaseUrl(property(
                "hotspot.feedparser.acceptance.workerBaseUrl",
                "http://127.0.0.1:19092"
        ));
        properties.setAuthToken(property(
                "hotspot.feedparser.acceptance.workerAuthToken",
                ""
        ));
        properties.setConnectTimeoutMillis(1_000);
        properties.setResponseTimeoutMillis(5_000);
        properties.setDailyRequestBudget(100);
        properties.setLegacyEmergencyFallbackEnabled(true);
        return properties;
    }

    private HotspotFetchChannelDTO channel(
            String feedUrl,
            String primary,
            String fallback,
            String shadow
    ) {
        ObjectNode policy = JsonPayloads.objectNode();
        policy.put("primary", primary);
        policy.put("fallback", fallback);
        policy.put("shadow", shadow);
        ObjectNode config = JsonPayloads.objectNode();
        config.put("feedUrl", feedUrl);
        config.put("sourceName", "Feedparser acceptance");
        config.put("referer", origin(feedUrl));
        config.set("feedParserPolicy", policy);
        return new HotspotFetchChannelDTO(
                "feedparser-acceptance",
                "Feedparser acceptance",
                "rss",
                origin(feedUrl),
                JsonPayloads.toJsonString(config)
        );
    }

    private List<String> feedUrls() {
        String configured = property("hotspot.feedparser.acceptance.urls", "");
        if (configured.isBlank()) {
            return DEFAULT_FEED_URLS;
        }
        return java.util.Arrays.stream(configured.split(","))
                .map(String::strip)
                .filter(value -> !value.isBlank())
                .distinct()
                .toList();
    }

    private Set<String> stableIdentities(List<HotspotFetchedItem> items) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (HotspotFetchedItem item : items == null ? List.<HotspotFetchedItem>of() : items) {
            if (item == null) {
                continue;
            }
            result.add(firstNotBlank(
                    clean(item.externalId()),
                    clean(item.canonicalUrl()),
                    clean(item.url()),
                    clean(item.title())
            ));
        }
        return result;
    }

    private void writeReport(
            List<ObjectNode> attempts,
            AcceptanceCandidate accepted
    ) throws Exception {
        ObjectNode report = JsonPayloads.objectNode();
        report.put("generatedAt", Instant.now().toString());
        report.put("passed", accepted != null);
        report.put("hardTimeoutSeconds", ACCEPTANCE_TIMEOUT.toSeconds());
        if (accepted != null) {
            report.put("acceptedFeedUrl", accepted.feedUrl());
            report.put("romeItemCount", accepted.romeItemCount());
            report.put("feedparserItemCount", accepted.feedparserItemCount());
        }
        ArrayNode attemptNodes = report.putArray("attempts");
        attempts.forEach(attemptNodes::add);
        Path output = Path.of(
                property(
                        "hotspot.feedparser.acceptance.report",
                        "target/hotspot-feedparser/production-acceptance.json"
                )
        );
        Files.createDirectories(output.toAbsolutePath().getParent());
        Files.writeString(
                output,
                JsonPayloads.toJsonString(report),
                StandardCharsets.UTF_8
        );
    }

    private String origin(String url) {
        try {
            java.net.URI uri = java.net.URI.create(url);
            return uri.getScheme() + "://" + uri.getAuthority() + "/";
        } catch (RuntimeException ex) {
            return url;
        }
    }

    private String clean(String value) {
        return JsonPayloads.text(value).toLowerCase(Locale.ROOT);
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return "";
    }

    private String limited(String value) {
        String text = JsonPayloads.text(value);
        return text.length() <= 512 ? text : text.substring(0, 512);
    }

    private String property(String key, String fallback) {
        return JsonPayloads.blankDefault(System.getProperty(key), fallback);
    }

    private int integerProperty(String key, int fallback) {
        try {
            return Integer.parseInt(System.getProperty(key, Integer.toString(fallback)));
        } catch (NumberFormatException ex) {
            return fallback;
        }
    }

    private boolean booleanProperty(String key, boolean fallback) {
        String value = System.getProperty(key);
        return value == null || value.isBlank() ? fallback : Boolean.parseBoolean(value);
    }

    private record FetchOutcome(
            HotspotFetchResult result,
            JsonNode feedParserDiagnostic,
            JsonNode shadow
    ) {
    }

    private record AcceptanceCandidate(
            String feedUrl,
            int romeItemCount,
            int feedparserItemCount
    ) {
    }

    /**
     * 仅用于验证严重差异能够触发回滚建议，不进入生产代码。
     */
    private static final class DivergentWorker implements HotspotFeedParserWorker {

        private final HotspotFeedParserWorker delegate;

        private DivergentWorker(HotspotFeedParserWorker delegate) {
            this.delegate = delegate;
        }

        @Override
        public boolean available() {
            return delegate.available();
        }

        @Override
        public WorkerParseResult parse(WorkerParseRequest request) {
            WorkerParseResult result = delegate.parse(request);
            List<HotspotFetchedItem> items = new ArrayList<>(result.items());
            if (!items.isEmpty()) {
                HotspotFetchedItem first = items.getFirst();
                items.set(0, new HotspotFetchedItem(
                        "forced divergence " + first.title(),
                        first.source(),
                        first.url(),
                        first.canonicalUrl(),
                        first.finalUrl(),
                        first.clickUrl(),
                        first.imageUrl(),
                        first.coverSource(),
                        first.coverConfidence(),
                        first.coverFallbackReason(),
                        first.hot(),
                        first.rawHeatValue(),
                        first.heatSignalType(),
                        first.heatConfidence(),
                        first.description(),
                        first.publishedAt(),
                        first.publishedAtRawText(),
                        first.publishedAtSource(),
                        first.publishedAtPrecision(),
                        first.publishedAtConfidence(),
                        first.externalId(),
                        first.rankNo(),
                        first.rankConfidence(),
                        first.rawHeatText(),
                        first.metricType(),
                        first.metricUnit(),
                        first.metricConfidence(),
                        first.metricJson(),
                        first.author(),
                        first.mobileUrl(),
                        first.extractPathJson(),
                        first.fieldCoverageJson(),
                        first.rawPayloadDigest(),
                        first.contentFormat(),
                        first.contentBody(),
                        first.sourceUpdatedAt(),
                        first.authors(),
                        first.media(),
                        first.sourceLifecycle()
                ));
            }
            return new WorkerParseResult(
                    result.engineVersion(),
                    result.workerVersion(),
                    items,
                    result.diagnosticJson()
            );
        }
    }
}
