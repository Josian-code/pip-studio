package com.pip.studio.module.external.hotspot;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class HotspotInventoryLiveProbeRunnerTest {

    @Test
    void zeroInputRssHubTemplateCanResolveToProviderUrl() throws Exception {
        Path baseline = tempDir.resolve("channel-verification.jsonl");
        Files.writeString(baseline, """
                {"workbookHash":"hash","inventoryKey":"RSS:example:/example/:category?","channelKind":"rss","channelName":"Example","expectedMode":"rss","platformKey":"example","channelKey":"/example/:category?","sourceUrl":"","directoryType":"参数模板","sourceCandidates":["/example/:category?"],"templateCompilation":{"compiled":true,"route":"/example/:category?","requiredParameters":[],"optionalParameters":["category"]},"status":"REQUIRES_CONFIGURATION"}
                """);
        Path output = tempDir.resolve("live-probe-results.jsonl");
        Path stopFile = tempDir.resolve("STOP");
        AtomicReference<String> resolvedUrl = new AtomicReference<>();
        HotspotInventoryLiveProbeRunner.ProbeFetcher fetcher =
                new HotspotInventoryLiveProbeRunner.ProbeFetcher() {
                    @Override
                    public HotspotInventoryLiveProbeRunner.ProbeAttempt fetch(
                            HotspotInventoryLiveProbeRunner.ProbeTarget target,
                            int itemLimit
                    ) {
                        resolvedUrl.set(target.resolvedFeedUrl("https://rsshub.example"));
                        return new HotspotInventoryLiveProbeRunner.ProbeAttempt(
                                200, 1, false, false, "", ""
                        );
                    }
                };

        HotspotInventoryLiveProbeRunner.RunConfig config =
                new HotspotInventoryLiveProbeRunner.RunConfig(
                        baseline,
                        output,
                        stopFile,
                        1,
                        1,
                        0,
                        0,
                        5,
                        "",
                        0,
                        true,
                        "https://rsshub.example",
                        Set.of(),
                        Set.of()
                );

        HotspotInventoryLiveProbeRunner.RunSummary summary =
                new HotspotInventoryLiveProbeRunner(fetcher).run(config);

        assertThat(summary.completedCount()).isEqualTo(1);
        assertThat(resolvedUrl.get()).isEqualTo("https://rsshub.example/example");
    }

    private static final String WORKBOOK_HASH = "workbook-hash";

    @TempDir
    Path tempDir;

    @Test
    void resumesCompletedInventoryKeysAndAppendsEachNewResult() throws Exception {
        Path baseline = tempDir.resolve("channel-verification.jsonl");
        Path output = tempDir.resolve("live-probe-results.jsonl");
        Path stopFile = tempDir.resolve("LIVE_PROBE_STOP");
        Files.writeString(
                baseline,
                baselineLine("RSS:alpha:first", "https://feeds.alpha.example/first.xml")
                        + baselineLine("RSS:beta:second", "https://feeds.beta.example/second.xml")
                        + baselineLine("RSS:alpha:third", "https://feeds.alpha.example/third.xml"),
                StandardCharsets.UTF_8
        );
        Files.writeString(
                output,
                """
                        {"schemaVersion":"hotspot-live-probe-result-v1","workbookHash":"workbook-hash","inventoryKey":"RSS:alpha:first","status":"PASS"}
                        """,
                StandardCharsets.UTF_8
        );
        List<String> fetchedKeys = new CopyOnWriteArrayList<>();
        HotspotInventoryLiveProbeRunner.ProbeFetcher fetcher = (target, itemLimit) -> {
            fetchedKeys.add(target.inventoryKey());
            return new HotspotInventoryLiveProbeRunner.ProbeAttempt(
                    200,
                    itemLimit,
                    false,
                    false,
                    "",
                    "token=must-not-leak"
            );
        };

        HotspotInventoryLiveProbeRunner.RunSummary summary =
                new HotspotInventoryLiveProbeRunner(fetcher).run(config(baseline, output, stopFile));

        assertThat(summary.resumedCount()).isEqualTo(1);
        assertThat(summary.submittedCount()).isEqualTo(2);
        assertThat(summary.completedCount()).isEqualTo(2);
        assertThat(summary.passCount()).isEqualTo(2);
        assertThat(fetchedKeys)
                .containsExactlyInAnyOrder("RSS:beta:second", "RSS:alpha:third");
        List<String> outputLines = Files.readAllLines(output, StandardCharsets.UTF_8);
        assertThat(outputLines).hasSize(3);
        assertThat(outputLines.get(1) + outputLines.get(2))
                .doesNotContain("must-not-leak")
                .contains("token=<redacted>");
    }

    @Test
    void stopFilePreventsNewSubmissionsWithoutCorruptingOutput() throws Exception {
        Path baseline = tempDir.resolve("channel-verification.jsonl");
        Path output = tempDir.resolve("live-probe-results.jsonl");
        Path stopFile = tempDir.resolve("LIVE_PROBE_STOP");
        Files.writeString(
                baseline,
                baselineLine("RSS:alpha:first", "https://feeds.alpha.example/first.xml"),
                StandardCharsets.UTF_8
        );
        Files.createFile(stopFile);
        HotspotInventoryLiveProbeRunner.ProbeFetcher fetcher = (target, itemLimit) -> {
            throw new AssertionError("stop file should prevent probe submission");
        };

        HotspotInventoryLiveProbeRunner.RunSummary summary =
                new HotspotInventoryLiveProbeRunner(fetcher).run(config(baseline, output, stopFile));

        assertThat(summary.stopped()).isTrue();
        assertThat(summary.submittedCount()).isZero();
        assertThat(Files.readString(output, StandardCharsets.UTF_8)).isEmpty();
    }

    @Test
    void truncatesIncompleteTrailingResultBeforeResume() throws Exception {
        Path baseline = tempDir.resolve("channel-verification.jsonl");
        Path output = tempDir.resolve("live-probe-results.jsonl");
        Path stopFile = tempDir.resolve("LIVE_PROBE_STOP");
        Files.writeString(
                baseline,
                baselineLine("RSS:alpha:first", "https://feeds.alpha.example/first.xml")
                        + baselineLine("RSS:beta:second", "https://feeds.beta.example/second.xml"),
                StandardCharsets.UTF_8
        );
        Files.writeString(
                output,
                """
                        {"schemaVersion":"hotspot-live-probe-result-v1","workbookHash":"workbook-hash","inventoryKey":"RSS:alpha:first","status":"PASS"}
                        {"schemaVersion":"hotspot-live-probe-result-v1","workbookHash":"workbook-hash","inventoryKey":"RSS:beta:second"
                        """.stripTrailing(),
                StandardCharsets.UTF_8
        );
        HotspotInventoryLiveProbeRunner.ProbeFetcher fetcher = (target, itemLimit) ->
                new HotspotInventoryLiveProbeRunner.ProbeAttempt(
                        200,
                        1,
                        false,
                        false,
                        "",
                        ""
                );

        HotspotInventoryLiveProbeRunner.RunSummary summary =
                new HotspotInventoryLiveProbeRunner(fetcher).run(config(baseline, output, stopFile));

        assertThat(summary.resumedCount()).isEqualTo(1);
        assertThat(summary.submittedCount()).isEqualTo(1);
        assertThat(Files.readAllLines(output, StandardCharsets.UTF_8)).hasSize(2);
    }

    @Test
    void classifiesStructuredHttpAndNetworkFailures() {
        assertThat(classification(401)).isEqualTo("REQUIRES_AUTH:http_401");
        assertThat(classification(403)).isEqualTo("ANTI_BOT_RESTRICTED:http_403");
        assertThat(classification(404)).isEqualTo("REFERENCE_OBSOLETE:http_404");
        assertThat(classification(429)).isEqualTo("ANTI_BOT_RESTRICTED:http_429");
        assertThat(classification(503)).isEqualTo("UPSTREAM_UNAVAILABLE:http_503");
        assertThat(HotspotInventoryLiveProbeRunner.classifyFailure(
                0,
                14003,
                "cause=ConnectException: timed out",
                null
        )).isEqualTo(new HotspotInventoryLiveProbeRunner.FailureClassification(
                "NETWORK_RESTRICTED",
                "network_unreachable"
        ));
        assertThat(HotspotInventoryLiveProbeRunner.classifyFailure(
                0,
                14003,
                "热点渠道请求总超时",
                null
        )).isEqualTo(new HotspotInventoryLiveProbeRunner.FailureClassification(
                "NETWORK_RESTRICTED",
                "network_unreachable"
        ));
        assertThat(HotspotInventoryLiveProbeRunner.classifyFailure(
                200,
                14005,
                "热点来源返回非 Feed JSON，business_status=404，message=404 Not Found",
                null
        )).isEqualTo(new HotspotInventoryLiveProbeRunner.FailureClassification(
                "REFERENCE_OBSOLETE",
                "upstream_business_not_found"
        ));
        assertThat(HotspotInventoryLiveProbeRunner.classifyFailure(
                200,
                14005,
                "RSS 来源未提供可用 Feed：自动发现地址仍返回 HTML",
                null
        )).isEqualTo(new HotspotInventoryLiveProbeRunner.FailureClassification(
                "REFERENCE_OBSOLETE",
                "feed_not_discoverable"
        ));
    }

    @Test
    void retriesOnlyLatestResultsWhoseStatusWasRequested() throws Exception {
        Path baseline = tempDir.resolve("channel-verification.jsonl");
        Path output = tempDir.resolve("live-probe-results.jsonl");
        Path stopFile = tempDir.resolve("LIVE_PROBE_STOP");
        Files.writeString(
                baseline,
                baselineLine("RSS:alpha:first", "https://feeds.alpha.example/first.xml")
                        + baselineLine("RSS:beta:second", "https://feeds.beta.example/second.xml"),
                StandardCharsets.UTF_8
        );
        Files.writeString(
                output,
                """
                        {"schemaVersion":"hotspot-live-probe-result-v1","workbookHash":"workbook-hash","inventoryKey":"RSS:alpha:first","status":"COLLECTOR_DEFECT"}
                        {"schemaVersion":"hotspot-live-probe-result-v1","workbookHash":"workbook-hash","inventoryKey":"RSS:beta:second","status":"PASS"}
                        """,
                StandardCharsets.UTF_8
        );
        List<String> fetchedKeys = new CopyOnWriteArrayList<>();
        HotspotInventoryLiveProbeRunner.ProbeFetcher fetcher = (target, itemLimit) -> {
            fetchedKeys.add(target.inventoryKey());
            return new HotspotInventoryLiveProbeRunner.ProbeAttempt(200, 1, false, false, "", "");
        };

        HotspotInventoryLiveProbeRunner.RunSummary summary =
                new HotspotInventoryLiveProbeRunner(fetcher).run(
                        config(baseline, output, stopFile, Set.of("COLLECTOR_DEFECT"))
                );

        assertThat(summary.resumedCount()).isEqualTo(1);
        assertThat(summary.submittedCount()).isEqualTo(1);
        assertThat(fetchedKeys).containsExactly("RSS:alpha:first");
        assertThat(Files.readAllLines(output, StandardCharsets.UTF_8)).hasSize(3);
    }

    @Test
    void resumedCountOnlyIncludesKeysFromCurrentBaseline() throws Exception {
        Path baseline = tempDir.resolve("channel-verification.jsonl");
        Path output = tempDir.resolve("live-probe-results.jsonl");
        Path stopFile = tempDir.resolve("LIVE_PROBE_STOP");
        Files.writeString(
                baseline,
                baselineLine("RSS:alpha:first", "https://feeds.alpha.example/first.xml"),
                StandardCharsets.UTF_8
        );
        Files.writeString(
                output,
                """
                        {"schemaVersion":"hotspot-live-probe-result-v1","workbookHash":"workbook-hash","inventoryKey":"RSS:alpha:first","status":"PASS"}
                        {"schemaVersion":"hotspot-live-probe-result-v1","workbookHash":"workbook-hash","inventoryKey":"RSS:outside:second","status":"PASS"}
                        """,
                StandardCharsets.UTF_8
        );

        HotspotInventoryLiveProbeRunner.RunSummary summary =
                new HotspotInventoryLiveProbeRunner((target, itemLimit) -> {
                    throw new AssertionError("completed target should not be fetched");
                }).run(config(baseline, output, stopFile));

        assertThat(summary.inventoryCount()).isEqualTo(1);
        assertThat(summary.resumedCount()).isEqualTo(1);
        assertThat(summary.submittedCount()).isZero();
    }

    @Test
    void probesOnlyExplicitlyRequestedInventoryKeys() throws Exception {
        Path baseline = tempDir.resolve("channel-verification.jsonl");
        Path output = tempDir.resolve("live-probe-results.jsonl");
        Path stopFile = tempDir.resolve("LIVE_PROBE_STOP");
        Files.writeString(
                baseline,
                baselineLine("RSS:alpha:first", "https://feeds.alpha.example/first.xml")
                        + baselineLine("RSS:beta:second", "https://feeds.beta.example/second.xml"),
                StandardCharsets.UTF_8
        );
        List<String> fetchedKeys = new CopyOnWriteArrayList<>();
        HotspotInventoryLiveProbeRunner.ProbeFetcher fetcher = (target, itemLimit) -> {
            fetchedKeys.add(target.inventoryKey());
            return new HotspotInventoryLiveProbeRunner.ProbeAttempt(200, 1, false, false, "", "");
        };
        HotspotInventoryLiveProbeRunner.RunConfig runConfig =
                new HotspotInventoryLiveProbeRunner.RunConfig(
                        baseline,
                        output,
                        stopFile,
                        2,
                        1,
                        0,
                        0,
                        3,
                        "",
                        0,
                        true,
                        Set.of(),
                        Set.of("RSS:beta:second")
                );

        HotspotInventoryLiveProbeRunner.RunSummary summary =
                new HotspotInventoryLiveProbeRunner(fetcher).run(runConfig);

        assertThat(summary.submittedCount()).isEqualTo(1);
        assertThat(fetchedKeys).containsExactly("RSS:beta:second");
    }

    @Test
    void explicitRetryCanProbeAStatusAlreadyMergedIntoTheBaseline() throws Exception {
        Path baseline = tempDir.resolve("channel-verification.jsonl");
        Path output = tempDir.resolve("live-probe-results.jsonl");
        Path stopFile = tempDir.resolve("LIVE_PROBE_STOP");
        Files.writeString(
                baseline,
                """
                        {"workbookHash":"workbook-hash","inventoryKey":"RSS:alpha:first","channelKind":"rss","channelName":"Feed","expectedMode":"rss","sourceUrl":"https://feeds.alpha.example/first.xml","status":"NETWORK_RESTRICTED"}
                        """,
                StandardCharsets.UTF_8
        );
        Files.writeString(
                output,
                """
                        {"schemaVersion":"hotspot-live-probe-result-v1","workbookHash":"workbook-hash","inventoryKey":"RSS:alpha:first","status":"NETWORK_RESTRICTED"}
                        """,
                StandardCharsets.UTF_8
        );
        List<String> fetchedKeys = new CopyOnWriteArrayList<>();
        HotspotInventoryLiveProbeRunner.RunConfig runConfig =
                new HotspotInventoryLiveProbeRunner.RunConfig(
                        baseline,
                        output,
                        stopFile,
                        1,
                        1,
                        0,
                        0,
                        3,
                        "",
                        0,
                        true,
                        Set.of("NETWORK_RESTRICTED"),
                        Set.of("RSS:alpha:first")
                );

        HotspotInventoryLiveProbeRunner.RunSummary summary =
                new HotspotInventoryLiveProbeRunner((target, itemLimit) -> {
                    fetchedKeys.add(target.inventoryKey());
                    return new HotspotInventoryLiveProbeRunner.ProbeAttempt(
                            200,
                            1,
                            false,
                            false,
                            "",
                            ""
                    );
                }).run(runConfig);

        assertThat(summary.submittedCount()).isEqualTo(1);
        assertThat(fetchedKeys).containsExactly("RSS:alpha:first");
        assertThat(Files.readAllLines(output, StandardCharsets.UTF_8)).hasSize(2);
    }

    @Test
    void productionFetcherRoutesConfiguredJsonHtmlAndAdapterThroughBusinessServices() {
        HotspotFetchClient client = new HotspotFetchClient((url, referer) -> {
            if (url.endsWith("/html")) {
                return """
                        <html><body>
                          <article class="item">
                            <a class="title" href="https://example.com/html/1">HTML item</a>
                          </article>
                        </body></html>
                        """;
            }
            return """
                    {"items":[{"id":"json-1","title":"JSON item","url":"https://example.com/json/1"}]}
                    """;
        });
        HotspotInventoryLiveProbeRunner.DatabaseChannelConfig json = configuredChannel(
                "HOTLIST:example:json",
                101L,
                "json",
                "generic_json",
                """
                        {"apiUrl":"https://example.com/json","itemsPath":"items","externalIdPath":"id",
                         "titlePath":"title","urlPath":"url"}
                        """
        );
        HotspotInventoryLiveProbeRunner.DatabaseChannelConfig html = configuredChannel(
                "HOTLIST:example:html",
                102L,
                "html",
                "generic_html",
                """
                        {"pageUrl":"https://example.com/html","itemSelector":"article.item",
                         "titleSelector":"a.title","urlSelector":"a.title","urlAttribute":"href"}
                        """
        );
        HotspotInventoryLiveProbeRunner.DatabaseChannelConfig adapter = configuredChannel(
                "HOTLIST:example:adapter",
                103L,
                "adapter",
                "douyin_hot",
                """
                        {"apiUrl":"https://example.com/adapter","itemsPath":"items","externalIdPath":"id",
                         "titlePath":"title","urlPath":"url"}
                        """
        );
        Map<String, HotspotInventoryLiveProbeRunner.DatabaseChannelConfig> channels = Map.of(
                json.inventoryKey(), json,
                html.inventoryKey(), html,
                adapter.inventoryKey(), adapter
        );

        try (HotspotInventoryLiveProbeRunner.ProductionProbeFetcher fetcher =
                     new HotspotInventoryLiveProbeRunner.ProductionProbeFetcher(client, channels)) {
            HotspotInventoryLiveProbeRunner.ProbeAttempt jsonAttempt = fetcher.fetch(target(json), 5);
            HotspotInventoryLiveProbeRunner.ProbeAttempt htmlAttempt = fetcher.fetch(target(html), 5);
            HotspotInventoryLiveProbeRunner.ProbeAttempt adapterAttempt = fetcher.fetch(target(adapter), 5);
            assertThat(jsonAttempt.itemCount()).isEqualTo(1);
            assertThat(htmlAttempt.itemCount()).isEqualTo(1);
            assertThat(adapterAttempt.itemCount()).isEqualTo(1);
            assertThat(jsonAttempt.fieldCoverageJson()).contains("sampleCount", "title");
            assertThat(htmlAttempt.fieldCoverageJson()).contains("sampleCount", "title");
            assertThat(adapterAttempt.fieldCoverageJson()).contains("sampleCount", "title");
            assertThat(fetcher.metadata(target(adapter)))
                    .extracting(
                            HotspotInventoryLiveProbeRunner.ProbeMetadata::actualMode,
                            HotspotInventoryLiveProbeRunner.ProbeMetadata::channelId,
                            HotspotInventoryLiveProbeRunner.ProbeMetadata::collectConfigHash,
                            HotspotInventoryLiveProbeRunner.ProbeMetadata::adapterCode
                    )
                    .containsExactly("adapter", 103L, "config-hash", "douyin_hot");
        }
    }

    @Test
    void metadataResolvesRegistrableDomainFromTemplatedEndpointUrl() {
        HotspotInventoryLiveProbeRunner.DatabaseChannelConfig channel = configuredChannel(
                "HOTLIST:nowcoder:nowcoder",
                104L,
                "json",
                "generic_json",
                """
                        {"apiUrl":"https://gw-c.nowcoder.com/api/hot?ts={nowMillis}",
                         "itemsPath":"items","titlePath":"title","urlPath":"url"}
                        """
        );
        try (HotspotInventoryLiveProbeRunner.ProductionProbeFetcher fetcher =
                     new HotspotInventoryLiveProbeRunner.ProductionProbeFetcher(
                             new HotspotFetchClient((url, referer) -> "{}"),
                             Map.of(channel.inventoryKey(), channel)
                     )) {
            assertThat(fetcher.metadata(target(channel)).registrableDomain())
                    .isEqualTo("nowcoder.com");
        }
    }

    @Test
    void productionFetcherAllowsReferenceModeToDifferFromExecutableCollectionMode() {
        HotspotInventoryLiveProbeRunner.DatabaseChannelConfig channel = configuredChannel(
                "HOTLIST:example:reference-adapter",
                105L,
                "json",
                "generic_json",
                """
                        {"apiUrl":"https://example.com/json","itemsPath":"items",
                         "externalIdPath":"id","titlePath":"title","urlPath":"url"}
                        """
        );
        HotspotInventoryLiveProbeRunner.ProbeTarget target =
                new HotspotInventoryLiveProbeRunner.ProbeTarget(
                        WORKBOOK_HASH,
                        channel.inventoryKey(),
                        "hotlist",
                        channel.channelName(),
                        "adapter",
                        channel.platformKey(),
                        channel.channelKey(),
                        channel.sourceUrl(),
                        "NOT_TESTED",
                        "example.com"
                );
        HotspotFetchClient client = new HotspotFetchClient((url, referer) ->
                """
                        {"items":[{"id":"json-1","title":"JSON item","url":"https://example.com/json/1"}]}
                        """
        );

        try (HotspotInventoryLiveProbeRunner.ProductionProbeFetcher fetcher =
                     new HotspotInventoryLiveProbeRunner.ProductionProbeFetcher(
                             client,
                             Map.of(channel.inventoryKey(), channel)
                     )) {
            assertThat(fetcher.fetch(target, 5).itemCount()).isEqualTo(1);
            assertThat(fetcher.metadata(target).actualMode()).isEqualTo("json");
        }
    }

    @Test
    void missingDatabaseMappingIsClassifiedAsConfigurationGap() {
        assertThat(HotspotInventoryLiveProbeRunner.classifyFailure(
                0,
                14003,
                "热点验证目标缺少真实数据库渠道配置 validationInventoryKey=HOTLIST:example:missing",
                null
        )).isEqualTo(new HotspotInventoryLiveProbeRunner.FailureClassification(
                "REQUIRES_CONFIGURATION",
                "database_channel_config_missing"
        ));
    }

    @Test
    void productionFetcherResolvesFixedFeedRouteAgainstConfiguredProvider() {
        AtomicReference<String> requestedUrl = new AtomicReference<>("");
        HotspotFetchClient client = new HotspotFetchClient((url, referer) -> {
            requestedUrl.set(url);
            return """
                    <rss version="2.0">
                      <channel>
                        <item>
                          <guid>openai-news-1</guid>
                          <title>Provider-backed feed</title>
                          <link>https://example.com/openai-news-1</link>
                        </item>
                      </channel>
                    </rss>
                    """;
        });
        HotspotInventoryLiveProbeRunner.ProbeTarget target =
                new HotspotInventoryLiveProbeRunner.ProbeTarget(
                        WORKBOOK_HASH,
                        "RSS:openai:/openai/news",
                        "rss",
                        "OpenAI News",
                        "rss",
                        "openai",
                        "/openai/news",
                        "",
                        "固定频道",
                        "/openai/news",
                        "REQUIRES_CONFIGURATION",
                        "provider-instance"
                );

        try (HotspotInventoryLiveProbeRunner.ProductionProbeFetcher fetcher =
                     new HotspotInventoryLiveProbeRunner.ProductionProbeFetcher(
                             client,
                             Map.of(),
                             "https://rsshub.example/"
                     )) {
            HotspotInventoryLiveProbeRunner.ProbeAttempt attempt = fetcher.fetch(target, 5);

            assertThat(requestedUrl).hasValue("https://rsshub.example/openai/news");
            assertThat(attempt.itemCount()).isEqualTo(1);
            assertThat(fetcher.metadata(target).registrableDomain()).isEqualTo("rsshub.example");
        }
    }

    @Test
    void productionFetcherInjectsProviderIntoConfiguredDatabaseChannel() {
        AtomicReference<String> requestedUrl = new AtomicReference<>("");
        HotspotFetchClient client = new HotspotFetchClient((url, referer) -> {
            requestedUrl.set(url);
            return """
                    <rss version="2.0">
                      <channel>
                        <item>
                          <guid>github-trending-1</guid>
                          <title>Configured provider channel</title>
                          <link>https://github.com/example/project</link>
                        </item>
                      </channel>
                    </rss>
                    """;
        });
        HotspotInventoryLiveProbeRunner.DatabaseChannelConfig channel = configuredChannel(
                "HOTLIST:github:provider",
                106L,
                "adapter",
                "rss_hotlist_adapter",
                """
                        {
                          "providerManaged":true,
                          "providerType":"rsshub",
                          "route":"/github/trending/daily",
                          "feedKind":"hotlist",
                          "rankingOrder":"feed_order",
                          "snapshotMode":"full",
                          "minimumSnapshotItemCount":1
                        }
                        """
        );

        try (HotspotInventoryLiveProbeRunner.ProductionProbeFetcher fetcher =
                     new HotspotInventoryLiveProbeRunner.ProductionProbeFetcher(
                             client,
                             Map.of(channel.inventoryKey(), channel),
                             "https://rsshub.example"
                     )) {
            HotspotInventoryLiveProbeRunner.ProbeAttempt attempt = fetcher.fetch(target(channel), 5);

            assertThat(requestedUrl).hasValue("https://rsshub.example/github/trending/daily");
            assertThat(attempt.itemCount()).isEqualTo(1);
            assertThat(fetcher.metadata(target(channel)).registrableDomain())
                    .isEqualTo("rsshub.example");
        }
    }

    private String classification(int statusCode) {
        HotspotInventoryLiveProbeRunner.FailureClassification classification =
                HotspotInventoryLiveProbeRunner.classifyFailure(statusCode, 14003, "", null);
        return classification.status() + ":" + classification.reasonCode();
    }

    private HotspotInventoryLiveProbeRunner.RunConfig config(
            Path baseline,
            Path output,
            Path stopFile
    ) {
        return config(baseline, output, stopFile, Set.of());
    }

    private HotspotInventoryLiveProbeRunner.RunConfig config(
            Path baseline,
            Path output,
            Path stopFile,
            Set<String> retryStatuses
    ) {
        return new HotspotInventoryLiveProbeRunner.RunConfig(
                baseline,
                output,
                stopFile,
                2,
                1,
                0,
                0,
                3,
                "",
                0,
                true,
                retryStatuses,
                Set.of()
        );
    }

    private String baselineLine(String inventoryKey, String sourceUrl) {
        return """
                {"workbookHash":"%s","inventoryKey":"%s","channelKind":"rss","channelName":"Feed","expectedMode":"rss","sourceUrl":"%s","status":"NOT_TESTED"}
                """.formatted(WORKBOOK_HASH, inventoryKey, sourceUrl);
    }

    private HotspotInventoryLiveProbeRunner.DatabaseChannelConfig configuredChannel(
            String inventoryKey,
            long channelId,
            String collectMode,
            String adapterCode,
            String configJson
    ) {
        return new HotspotInventoryLiveProbeRunner.DatabaseChannelConfig(
                inventoryKey,
                channelId,
                "example",
                inventoryKey.substring(inventoryKey.lastIndexOf(':') + 1),
                "Example",
                collectMode,
                adapterCode,
                "https://example.com/" + collectMode,
                "https://example.com/",
                "config-hash",
                configJson,
                "rss",
                true,
                true,
                "global",
                "en-US",
                "UTC"
        );
    }

    private HotspotInventoryLiveProbeRunner.ProbeTarget target(
            HotspotInventoryLiveProbeRunner.DatabaseChannelConfig config
    ) {
        return new HotspotInventoryLiveProbeRunner.ProbeTarget(
                WORKBOOK_HASH,
                config.inventoryKey(),
                "hotlist",
                config.channelName(),
                config.collectMode(),
                config.platformKey(),
                config.channelKey(),
                config.sourceUrl(),
                "NOT_TESTED",
                "example.com"
        );
    }
}
