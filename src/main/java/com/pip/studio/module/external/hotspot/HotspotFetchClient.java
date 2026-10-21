package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotChannelBlockedStageEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.telemetry.HotspotCollectionTelemetry;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.config.threadpool.ThreadPoolConfig;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import jakarta.annotation.PreDestroy;
import org.apache.hc.client5.http.DnsResolver;
import org.apache.hc.client5.http.classic.methods.HttpUriRequestBase;
import org.apache.hc.client5.http.config.ConnectionConfig;
import org.apache.hc.client5.http.config.RequestConfig;
import org.apache.hc.client5.http.impl.classic.CloseableHttpClient;
import org.apache.hc.client5.http.impl.classic.CloseableHttpResponse;
import org.apache.hc.client5.http.impl.classic.HttpClients;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManager;
import org.apache.hc.client5.http.impl.io.PoolingHttpClientConnectionManagerBuilder;
import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpHost;
import org.apache.hc.core5.http.io.entity.StringEntity;
import org.apache.hc.core5.util.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.scheduling.TaskScheduler;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.URI;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.LinkedHashSet;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiFunction;
import java.util.function.Supplier;

/**
 * 热点渠道外部客户端，只负责公共 HTTP 请求和显式外部协议 adapter 调用。
 */
@Component
public class HotspotFetchClient {

    /**
     * 热点渠道响应体最大读取字节数。公开榜单只需要轻量元数据，超过该值直接失败，避免异常页面撑爆内存。
     */
    private static final int MAX_RESPONSE_BYTES = 5 * 1024 * 1024;
    /**
     * 非成功 HTTP 响应允许短暂传递的失败证据上限，单位字节。
     */
    private static final int MAX_FAILURE_EVIDENCE_BYTES = 512 * 1024;
    /**
     * WebSub hub 订阅动作只需要状态码和极小响应正文，限制响应体避免异常 hub 占用内存。
     */
    private static final int MAX_WEBSUB_HUB_RESPONSE_BYTES = 64 * 1024;
    /**
     * 热点渠道 HTTP 重定向最大跳转次数。每次跳转都重新做 URL 安全校验，避免公开地址跳到私网。
     */
    private static final int MAX_REDIRECTS = 5;
    /**
     * 接受的上游 Retry-After 最大秒数，超出一周视为异常响应并回退到本地失败策略。
     */
    private static final int MAX_RETRY_AFTER_SECONDS = 7 * 24 * 60 * 60;
    private final CloseableHttpClient httpClient;
    private final CloseableHttpClient directHttpClient;
    private final DnsResolver dnsResolver;
    private final TaskScheduler requestTimeoutScheduler;
    private final Runnable requestTimeoutSchedulerCloseAction;
    private final int connectionRequestTimeoutMillis;
    private final int responseTimeoutMillis;
    private final int requestTimeoutMillis;
    private final BiFunction<String, String, String> bodyLoader;
    private final boolean allowPrivateNetwork;
    private final boolean allowFakeIpNetwork;
    private final HotspotRawResponseCache rawResponseCache;
    private final HotspotChannelPlanCompiler channelPlanCompiler;
    private final HotspotWebCrawlPolicy webCrawlPolicy;
    private final BridgeFeedHotspotAdapter bridgeFeedAdapter;
    private final FeedHotspotAdapter feedAdapter;
    private final JsonApiHotspotAdapter jsonApiAdapter;
    private final HtmlHotspotAdapter htmlAdapter;
    private final ThreadLocal<String> telemetryCollectMode = ThreadLocal.withInitial(() -> "unknown");
    private final ThreadLocal<HotspotConfiguredRequest.Response> lastResponse =
            new ThreadLocal<>();
    private HotspotCollectionTelemetry telemetry;

    @Autowired
    public HotspotFetchClient(
            HotspotFetchProperties fetchProperties,
            HotspotRawResponseCache rawResponseCache,
            HotspotChannelPlanCompiler channelPlanCompiler,
            HotspotFeedParsingClient feedParsingClient,
            @Qualifier("hotspotHttpTimeoutScheduler") TaskScheduler requestTimeoutScheduler,
            @Qualifier("mgrAsyncExecutor") Executor mgrAsyncExecutor
    ) {
        this(
                createHttpRuntime(fetchProperties, requestTimeoutScheduler, mgrAsyncExecutor),
                null,
                false,
                fetchProperties.isAllowFakeIpNetwork(),
                rawResponseCache,
                channelPlanCompiler,
                feedParsingClient
        );
    }

    HotspotFetchClient() {
        this(
                createHttpRuntime(new HotspotFetchProperties()),
                null,
                false,
                true,
                null,
                new HotspotChannelPlanCompiler(),
                HotspotFeedParsingClient.localDefault()
        );
    }

    HotspotFetchClient(BiFunction<String, String, String> bodyLoader) {
        this(
                createHttpRuntime(new HotspotFetchProperties()),
                bodyLoader,
                false,
                true,
                null,
                new HotspotChannelPlanCompiler(),
                HotspotFeedParsingClient.localDefault()
        );
    }

    HotspotFetchClient(HotspotFetchProperties fetchProperties) {
        this(
                createHttpRuntime(fetchProperties),
                null,
                false,
                fetchProperties == null || fetchProperties.isAllowFakeIpNetwork(),
                null,
                new HotspotChannelPlanCompiler(),
                HotspotFeedParsingClient.localDefault()
        );
    }

    HotspotFetchClient(
            HotspotFetchProperties fetchProperties,
            boolean allowPrivateNetwork
    ) {
        this(
                createHttpRuntime(fetchProperties),
                null,
                allowPrivateNetwork,
                fetchProperties == null || fetchProperties.isAllowFakeIpNetwork(),
                null,
                new HotspotChannelPlanCompiler(),
                HotspotFeedParsingClient.localDefault()
        );
    }

    HotspotFetchClient(
            HotspotFetchProperties fetchProperties,
            HotspotRawResponseCache rawResponseCache,
            HotspotChannelPlanCompiler channelPlanCompiler,
            HotspotFeedParsingClient feedParsingClient,
            TaskScheduler requestTimeoutScheduler
    ) {
        this(
                fetchProperties,
                rawResponseCache,
                channelPlanCompiler,
                feedParsingClient,
                requestTimeoutScheduler,
                Runnable::run
        );
    }

    HotspotFetchClient(boolean allowPrivateNetwork) {
        this(
                createHttpRuntime(new HotspotFetchProperties()),
                null,
                allowPrivateNetwork,
                true,
                null,
                new HotspotChannelPlanCompiler(),
                HotspotFeedParsingClient.localDefault()
        );
    }

    private HotspotFetchClient(
            HttpRuntime httpRuntime,
            BiFunction<String, String, String> bodyLoader,
            boolean allowPrivateNetwork,
            boolean allowFakeIpNetwork,
            HotspotRawResponseCache rawResponseCache,
            HotspotChannelPlanCompiler channelPlanCompiler,
            HotspotFeedParsingClient feedParsingClient
    ) {
        this.httpClient = httpRuntime.httpClient();
        this.directHttpClient = httpRuntime.directHttpClient();
        this.dnsResolver = httpRuntime.dnsResolver();
        this.requestTimeoutScheduler = httpRuntime.requestTimeoutScheduler();
        this.requestTimeoutSchedulerCloseAction = httpRuntime.requestTimeoutSchedulerCloseAction();
        this.connectionRequestTimeoutMillis = httpRuntime.connectionRequestTimeoutMillis();
        this.responseTimeoutMillis = httpRuntime.responseTimeoutMillis();
        this.requestTimeoutMillis = httpRuntime.requestTimeoutMillis();
        this.bodyLoader = bodyLoader;
        this.allowPrivateNetwork = allowPrivateNetwork;
        this.allowFakeIpNetwork = allowFakeIpNetwork;
        this.rawResponseCache = rawResponseCache;
        this.channelPlanCompiler = channelPlanCompiler == null
                ? new HotspotChannelPlanCompiler()
                : channelPlanCompiler;
        this.webCrawlPolicy = new HotspotWebCrawlPolicy();
        this.bridgeFeedAdapter = BridgeFeedHotspotAdapter.withRequestLoader(
                this::requestResponse,
                feedParsingClient
        );
        this.feedAdapter = FeedHotspotAdapter.withRequestLoader(
                this::requestResponse,
                feedParsingClient
        );
        this.jsonApiAdapter = JsonApiHotspotAdapter.withResponseLoader(this::requestResponse);
        this.htmlAdapter = HtmlHotspotAdapter.withResponseLoader(this::requestResponse);
    }

    @Autowired(required = false)
    public void setTelemetry(HotspotCollectionTelemetry telemetry) {
        this.telemetry = telemetry;
    }

    static CloseableHttpClient createHttpClient(String proxyHost, int proxyPort) {
        HotspotFetchProperties properties = new HotspotFetchProperties();
        properties.setProxyHost(proxyHost);
        properties.setProxyPort(proxyPort);
        HotspotDnsResolver dnsResolver = HotspotDnsResolver.create(properties);
        return createHttpClient(properties, dnsResolver);
    }

    static boolean isProxyConfigured(String proxyHost, int proxyPort) {
        return proxyHost != null
                && !proxyHost.isBlank()
                && proxyPort > 0
                && proxyPort <= 65535;
    }

    private static HttpRuntime createHttpRuntime(HotspotFetchProperties fetchProperties) {
        ThreadPoolTaskScheduler timeoutScheduler = ThreadPoolConfig.createHotspotHttpTimeoutScheduler();
        return createHttpRuntime(fetchProperties, timeoutScheduler, timeoutScheduler::destroy);
    }

    private static HttpRuntime createHttpRuntime(
            HotspotFetchProperties fetchProperties,
            TaskScheduler requestTimeoutScheduler
    ) {
        return createHttpRuntime(fetchProperties, requestTimeoutScheduler, () -> {
        });
    }

    private static HttpRuntime createHttpRuntime(
            HotspotFetchProperties fetchProperties,
            TaskScheduler requestTimeoutScheduler,
            Runnable requestTimeoutSchedulerCloseAction
    ) {
        return createHttpRuntime(
                fetchProperties,
                requestTimeoutScheduler,
                requestTimeoutSchedulerCloseAction,
                Runnable::run
        );
    }

    private static HttpRuntime createHttpRuntime(
            HotspotFetchProperties fetchProperties,
            TaskScheduler requestTimeoutScheduler,
            Executor mgrAsyncExecutor
    ) {
        return createHttpRuntime(fetchProperties, requestTimeoutScheduler, () -> { }, mgrAsyncExecutor);
    }

    private static HttpRuntime createHttpRuntime(
            HotspotFetchProperties fetchProperties,
            TaskScheduler requestTimeoutScheduler,
            Runnable requestTimeoutSchedulerCloseAction,
            Executor mgrAsyncExecutor
    ) {
        HotspotFetchProperties properties = fetchProperties == null
                ? new HotspotFetchProperties()
                : fetchProperties;
        HotspotDnsResolver dnsResolver = HotspotDnsResolver.create(properties, mgrAsyncExecutor);
        CloseableHttpClient httpClient = createHttpClient(properties, dnsResolver);
        CloseableHttpClient directHttpClient = isProxyConfigured(
                properties.getProxyHost(),
                properties.getProxyPort()
        )
                ? createHttpClient(properties, dnsResolver, false)
                : httpClient;
        return new HttpRuntime(
                httpClient,
                directHttpClient,
                dnsResolver,
                requestTimeoutScheduler,
                requestTimeoutSchedulerCloseAction,
                positive(properties.getConnectionRequestTimeoutMillis(), 2000),
                positive(properties.getResponseTimeoutMillis(), 12000),
                positive(properties.getRequestTimeoutMillis(), 15000)
        );
    }

    private static CloseableHttpClient createHttpClient(
            HotspotFetchProperties properties,
            DnsResolver dnsResolver
    ) {
        return createHttpClient(properties, dnsResolver, true);
    }

    private static CloseableHttpClient createHttpClient(
            HotspotFetchProperties properties,
            DnsResolver dnsResolver,
            boolean applyConfiguredProxy
    ) {
        int connectTimeoutMillis = positive(properties.getConnectTimeoutMillis(), 5000);
        int connectionRequestTimeoutMillis = positive(properties.getConnectionRequestTimeoutMillis(), 2000);
        int responseTimeoutMillis = positive(properties.getResponseTimeoutMillis(), 12000);
        int maxConnections = positive(properties.getMaxConnections(), 256);
        int maxConnectionsPerRoute = Math.min(
                maxConnections,
                positive(properties.getMaxConnectionsPerRoute(), 32)
        );
        ConnectionConfig connectionConfig = ConnectionConfig.custom()
                .setConnectTimeout(Timeout.ofMilliseconds(connectTimeoutMillis))
                .build();
        PoolingHttpClientConnectionManager connectionManager =
                PoolingHttpClientConnectionManagerBuilder.create()
                        .setDnsResolver(dnsResolver)
                        .setMaxConnTotal(maxConnections)
                        .setMaxConnPerRoute(maxConnectionsPerRoute)
                        .setDefaultConnectionConfig(connectionConfig)
                        .build();
        RequestConfig requestConfig = RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(connectionRequestTimeoutMillis))
                .setResponseTimeout(Timeout.ofMilliseconds(responseTimeoutMillis))
                .setRedirectsEnabled(false)
                .setContentCompressionEnabled(true)
                .build();
        var builder = HttpClients.custom()
                .setConnectionManager(connectionManager)
                .setDefaultRequestConfig(requestConfig)
                .disableAutomaticRetries()
                .disableCookieManagement()
                .disableRedirectHandling();
        if (applyConfiguredProxy
                && isProxyConfigured(properties.getProxyHost(), properties.getProxyPort())) {
            builder.setProxy(new HttpHost(properties.getProxyHost().trim(), properties.getProxyPort()));
        }
        return builder.build();
    }

    private static int positive(int value, int fallback) {
        return value > 0 ? value : fallback;
    }

    /**
     * 按 Bridge Feed 协议抓取热点候选。
     *
     * @param channel 热点外部抓取渠道参数
     * @param limit   抓取数量
     * @return 热点候选和 adapter 诊断结果
     */
    public HotspotFetchResult fetchBridgeFeed(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = safeChannel(channel);
        channelPlanCompiler.compile(safeChannel);
        return observeParse("rss", () -> bridgeFeedAdapter.fetch(safeChannel, safeLimit(limit)));
    }

    /**
     * 按 RSS / Atom Feed 协议抓取热点候选。
     */
    public HotspotFetchResult fetchFeed(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = safeChannel(channel);
        channelPlanCompiler.compile(safeChannel);
        return observeParse("rss", () -> feedAdapter.fetch(safeChannel, safeLimit(limit)));
    }

    /**
     * 按 JSON API 协议抓取热点候选。
     */
    public HotspotFetchResult fetchJsonApi(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = safeChannel(channel);
        channelPlanCompiler.compile(safeChannel);
        return observeParse("json", () -> jsonApiAdapter.fetch(safeChannel, safeLimit(limit)));
    }

    /**
     * 按 HTML 页面协议抓取热点候选。
     */
    public HotspotFetchResult fetchHtml(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = safeChannel(channel);
        channelPlanCompiler.compile(safeChannel);
        JsonNode config = JsonPayloads.parseJson(safeChannel.rawConfigJson());
        String endpointUrl = HotspotEndpointUrlRenderer.renderEndpointUrl(
                HotspotConfiguredEndpointResolver.resolveHtmlEndpointUrl(config),
                config,
                Instant.now().toEpochMilli()
        );
        boolean respectRobots = config.has("respectRobots")
                ? config.path("respectRobots").asBoolean(true)
                : bodyLoader == null;
        HotspotWebCrawlPolicy.Decision crawlDecision = webCrawlPolicy.evaluate(
                endpointUrl,
                respectRobots,
                config.path("discoverSitemap").asBoolean(false),
                configuredSitemapUrls(config),
                url -> requestResponse(HotspotConfiguredRequest.get(url, endpointUrl))
        );
        if (!crawlDecision.allowed()) {
            return robotsBlockedResult(safeChannel, crawlDecision);
        }
        return observeParse("html", () -> withWebCrawlDiagnostic(
                htmlAdapter.fetch(safeChannel, safeLimit(limit)),
                crawlDecision
        ));
    }

    /** 完整成功时只释放当前线程的响应引用，不复制失败证据。 */
    public void clearResponseEvidence() {
        lastResponse.remove();
    }

    /** 仅在部分成功或失败时复制原始响应，保留证据的防御性复制边界。 */
    public HotspotFailureEvidencePayload takeFailureEvidencePayload() {
        HotspotConfiguredRequest.Response response = lastResponse.get();
        lastResponse.remove();
        if (response == null || response.payloadBytes() <= 0L) {
            return new HotspotFailureEvidencePayload(new byte[0], "");
        }
        return new HotspotFailureEvidencePayload(
                response.bodyBytes(),
                response.firstHeaderValue("Content-Type")
        );
    }

    /**
     * 使用热点统一 HTTP Runtime 向 WebSub hub 提交表单。
     *
     * @param hubUrl   hub 地址
     * @param formBody application/x-www-form-urlencoded 请求体
     * @return hub 响应
     */
    HotspotConfiguredRequest.Response submitWebSubHubForm(String hubUrl, String formBody) {
        HotspotConfiguredRequest request = new HotspotConfiguredRequest(
                hubUrl,
                "",
                Map.of(),
                Map.of(),
                "POST",
                formBody,
                "application/x-www-form-urlencoded; charset=utf-8"
        );
        Supplier<HotspotConfiguredRequest.Response> action = () -> {
            long startedNanos = System.nanoTime();
            try {
                return sendWithRedirects(
                        request,
                        startedNanos,
                        MAX_WEBSUB_HUB_RESPONSE_BYTES,
                        true
                );
            } catch (HotspotUpstreamRateLimitException | HotspotFetchEvidenceException ex) {
                throw ex;
            } catch (BusinessException ex) {
                throw ex;
            } catch (Exception ex) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, ex);
            }
        };
        return telemetry == null
                ? action.get()
                : telemetry.observe(
                        HotspotCollectionTelemetry.FETCH,
                        "rss",
                        "websub",
                        action
                );
    }

    private HotspotFetchChannelDTO safeChannel(HotspotFetchChannelDTO channel) {
        return channel == null ? new HotspotFetchChannelDTO("") : channel;
    }

    private int safeLimit(int limit) {
        return Math.max(0, limit);
    }

    private List<String> configuredSitemapUrls(JsonNode config) {
        LinkedHashSet<String> result = new LinkedHashSet<>();
        String single = JsonPayloads.textField(config, "sitemapUrl");
        if (!single.isBlank()) {
            result.add(single);
        }
        JsonNode values = config == null ? null : config.get("sitemapUrls");
        if (values != null && values.isArray()) {
            values.forEach(value -> {
                String url = JsonPayloads.nodeText(value).strip();
                if (!url.isBlank()) {
                    result.add(url);
                }
            });
        }
        return List.copyOf(result);
    }

    private HotspotFetchResult robotsBlockedResult(
            HotspotFetchChannelDTO channel,
            HotspotWebCrawlPolicy.Decision decision
    ) {
        return new HotspotFetchResult(
                channel.sourceKey(),
                channel.sourceName(),
                Instant.now().toString(),
                List.of(),
                true,
                false,
                HotspotChannelBlockedStageEnum.LEGAL_BLOCKED.getValue(),
                "robots_disallowed",
                "robots.txt 禁止抓取该 HTML 来源",
                "",
                webCrawlDiagnostic(decision).toString()
        );
    }

    private HotspotFetchResult withWebCrawlDiagnostic(
            HotspotFetchResult source,
            HotspotWebCrawlPolicy.Decision decision
    ) {
        HotspotFetchResult safeSource = source == null
                ? HotspotFetchResult.success(new HotspotFetchChannelDTO(""), List.of(), "parse", true)
                : source;
        var diagnostic = JsonPayloads.parseJson(safeSource.diagnosticJson()).deepCopy();
        var root = diagnostic != null && diagnostic.isObject()
                ? (com.fasterxml.jackson.databind.node.ObjectNode) diagnostic
                : JsonPayloads.objectNode();
        root.set("webCrawlPolicy", webCrawlDiagnostic(decision));
        return new HotspotFetchResult(
                safeSource.sourceKey(),
                safeSource.sourceName(),
                safeSource.fetchedAt(),
                safeSource.items(),
                safeSource.adapterVersion(),
                safeSource.configVersion(),
                safeSource.requestProfile(),
                safeSource.runtimeBudgetJson(),
                safeSource.fieldCoverageJson(),
                safeSource.partial(),
                safeSource.retryable(),
                safeSource.blockedStage(),
                safeSource.errorCode(),
                safeSource.errorMessage(),
                safeSource.rawPayloadDigest(),
                JsonPayloads.toJsonString(root),
                safeSource.notModified(),
                safeSource.statusCode(),
                safeSource.payloadBytes(),
                safeSource.durationMillis()
        );
    }

    private com.fasterxml.jackson.databind.node.ObjectNode webCrawlDiagnostic(
            HotspotWebCrawlPolicy.Decision decision
    ) {
        HotspotWebCrawlPolicy.Decision safeDecision = decision == null
                ? HotspotWebCrawlPolicy.Decision.allowed("unavailable_allow", "", 0L, List.of(), 0, "")
                : decision;
        var diagnostic = JsonPayloads.objectNode();
        diagnostic.put("allowed", safeDecision.allowed());
        diagnostic.put("status", safeDecision.status());
        diagnostic.put("robotsUrl", safeDecision.robotsUrl());
        diagnostic.put("crawlDelayMillis", safeDecision.crawlDelayMillis());
        diagnostic.put("sitemapEntryCount", safeDecision.sitemapEntryCount());
        diagnostic.put("latestSitemapModified", safeDecision.latestSitemapModified());
        diagnostic.set("sitemapUrls", JsonPayloads.toJsonNode(safeDecision.sitemapUrls()));
        return diagnostic;
    }

    private String get(String url, String referer) {
        return request(HotspotConfiguredRequest.get(url, referer));
    }

    private String request(HotspotConfiguredRequest request) {
        return requireResponseBody(requestResponse(request).body());
    }

    private HotspotConfiguredRequest.Response requestResponse(HotspotConfiguredRequest request) {
        HotspotConfiguredRequest safeRequest = request == null ? HotspotConfiguredRequest.get("", "") : request;
        Supplier<HotspotConfiguredRequest.Response> action = () -> {
            HotspotConfiguredRequest.Response response = rawResponseCache != null
                    ? rawResponseCache.getOrLoad(safeRequest, () -> loadResponse(safeRequest))
                    : loadResponse(safeRequest);
            lastResponse.set(response);
            return response;
        };
        return telemetry == null
                ? action.get()
                : telemetry.observe(
                        HotspotCollectionTelemetry.FETCH,
                        telemetryCollectMode.get(),
                        "unknown",
                        action
                );
    }

    private <T> T observeParse(String collectMode, Supplier<T> action) {
        String previous = telemetryCollectMode.get();
        telemetryCollectMode.set(collectMode);
        lastResponse.remove();
        try {
            return telemetry == null
                    ? action.get()
                    : telemetry.observe(
                            HotspotCollectionTelemetry.PARSE,
                            collectMode,
                            "unknown",
                            action
                    );
        } catch (HotspotUpstreamRateLimitException | HotspotFetchEvidenceException ex) {
            lastResponse.remove();
            throw ex;
        } catch (RuntimeException ex) {
            HotspotConfiguredRequest.Response response = lastResponse.get();
            HotspotFailureEvidencePayload evidencePayload = takeFailureEvidencePayload();
            if (evidencePayload.available()) {
                throw new HotspotFetchEvidenceException(
                        ex,
                        evidencePayload,
                        response == null ? 0 : response.statusCode()
                );
            }
            throw ex;
        } finally {
            telemetryCollectMode.set(previous);
        }
    }

    private HotspotConfiguredRequest.Response loadResponse(HotspotConfiguredRequest safeRequest) {
        long startedNanos = System.nanoTime();
        try {
            if (bodyLoader != null) {
                return new HotspotConfiguredRequest.Response(
                        bodyLoader.apply(safeRequest.url(), JsonPayloads.text(safeRequest.referer())),
                        Map.of(),
                        safeRequest.url()
                );
            }
            return sendWithRedirects(
                    safeRequest,
                    startedNanos,
                    safeRequest.maxResponseBytes() > 0
                            ? safeRequest.maxResponseBytes()
                            : MAX_RESPONSE_BYTES,
                    false
            );
        } catch (HotspotUpstreamRateLimitException | HotspotFetchEvidenceException ex) {
            throw ex;
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, ex);
        }
    }

    private HotspotConfiguredRequest.Response sendWithRedirects(
            HotspotConfiguredRequest request,
            long startedNanos,
            int maxResponseBytes,
            boolean allowEmptySuccess
    ) throws Exception {
        URI uri = validateExternalFetchUri(request.url(), request.trustedPrivateNetworkOrigin());
        String method = request.method();
        String body = request.body();
        String contentType = request.contentType();
        long requestDeadlineMillis = effectiveRequestTimeoutMillis(request, uri);
        List<HotspotConfiguredRequest.RedirectHop> redirectChain = new ArrayList<>();
        for (int redirectCount = 0; redirectCount <= MAX_REDIRECTS; redirectCount++) {
            long remainingMillis = remainingRequestMillis(startedNanos, requestDeadlineMillis);
            if (remainingMillis <= 0L) {
                throw requestDeadlineExceeded();
            }
            HttpUriRequestBase httpRequest = buildHttpRequest(request, uri, method, body, contentType);
            AtomicBoolean deadlineExceeded = new AtomicBoolean(false);
            ScheduledFuture<?> cancellation = requestTimeoutScheduler.schedule(
                    () -> {
                        deadlineExceeded.set(true);
                        httpRequest.cancel();
                    },
                    Instant.now().plusMillis(remainingMillis)
            );
            if (cancellation == null) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道请求超时调度失败");
            }
            try (CloseableHttpResponse response = httpClientFor(request, uri).execute(httpRequest)) {
                int statusCode = response.getCode();
                if (isRedirectStatus(statusCode)) {
                    Header locationHeader = response.getFirstHeader("Location");
                    String location = locationHeader == null ? "" : locationHeader.getValue();
                    if (location.isBlank()) {
                        throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道重定向缺少 Location");
                    }
                    URI nextUri = validateExternalFetchUri(
                            uri.resolve(location).toString(),
                            request.trustedPrivateNetworkOrigin()
                    );
                    redirectChain.add(new HotspotConfiguredRequest.RedirectHop(
                            statusCode,
                            uri.toString(),
                            nextUri.toString()
                    ));
                    uri = nextUri;
                    if (!matchesTrustedPrivateNetworkOrigin(uri, request.trustedPrivateNetworkOrigin())) {
                        requestDeadlineMillis = Math.min(requestDeadlineMillis, requestTimeoutMillis);
                    }
                    if (statusCode == 303 || ("POST".equals(method) && (statusCode == 301 || statusCode == 302))) {
                        method = "GET";
                        body = "";
                        contentType = "";
                    }
                    continue;
                }
                Map<String, List<String>> headers = responseHeaders(response.getHeaders());
                if (statusCode == 429) {
                    int retryAfterSeconds = retryAfterSeconds(
                            firstHeaderValue(headers, "Retry-After"),
                            Instant.now()
                    );
                    throw new HotspotUpstreamRateLimitException(
                            statusCode,
                            retryAfterSeconds,
                            retryAfterSeconds <= 0
                                    ? ""
                                    : Instant.now().plusSeconds(retryAfterSeconds).toString()
                    );
                }
                if (statusCode == 304) {
                    return new HotspotConfiguredRequest.Response(
                            new byte[0],
                            statusCode,
                            headers,
                            uri.toString(),
                            elapsedMillis(startedNanos),
                            redirectChain
                    );
                }
                if (statusCode < 200
                        || statusCode >= 300
                        || (!allowEmptySuccess && (statusCode == 202 || statusCode == 204))) {
                    HotspotFailureEvidencePayload evidencePayload = failureEvidencePayload(response);
                    BusinessException failure = new BusinessException(
                            Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                            "热点渠道返回异常 HTTP 状态，statusCode=" + statusCode
                    );
                    throw new HotspotFetchEvidenceException(failure, evidencePayload, statusCode);
                }
                Header contentLengthHeader = response.getFirstHeader("Content-Length");
                assertContentLengthSupported(
                        contentLengthHeader == null ? "" : contentLengthHeader.getValue(),
                        maxResponseBytes
                );
                HttpEntity entity = response.getEntity();
                return new HotspotConfiguredRequest.Response(
                        readBoundedBody(
                                entity == null ? null : entity.getContent(),
                                maxResponseBytes
                        ),
                        statusCode,
                        headers,
                        uri.toString(),
                        elapsedMillis(startedNanos),
                        redirectChain
                );
            } catch (Exception ex) {
                if (deadlineExceeded.get()) {
                    throw requestDeadlineExceeded();
                }
                throw ex;
            } finally {
                cancellation.cancel(false);
            }
        }
        throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道重定向次数过多");
    }

    private long remainingRequestMillis(long startedNanos, long requestDeadlineMillis) {
        long elapsedNanos = Math.max(0L, System.nanoTime() - startedNanos);
        long deadlineNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(1L, requestDeadlineMillis));
        return TimeUnit.NANOSECONDS.toMillis(Math.max(0L, deadlineNanos - elapsedNanos));
    }

    private long effectiveRequestTimeoutMillis(HotspotConfiguredRequest request, URI uri) {
        if (request == null
                || !matchesTrustedPrivateNetworkOrigin(uri, request.trustedPrivateNetworkOrigin())
                || request.trustedProviderRequestTimeoutMillis() <= 0) {
            return requestTimeoutMillis;
        }
        return request.trustedProviderRequestTimeoutMillis();
    }

    private CloseableHttpClient httpClientFor(HotspotConfiguredRequest request, URI uri) {
        return request != null
                && matchesTrustedPrivateNetworkOrigin(uri, request.trustedPrivateNetworkOrigin())
                ? directHttpClient
                : httpClient;
    }

    private BusinessException requestDeadlineExceeded() {
        return new BusinessException(
                Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                "热点渠道请求总超时"
        );
    }

    private HotspotFailureEvidencePayload failureEvidencePayload(CloseableHttpResponse response) {
        if (response == null) {
            return new HotspotFailureEvidencePayload(new byte[0], "");
        }
        try {
            HttpEntity entity = response.getEntity();
            byte[] bytes = entity == null || entity.getContent() == null
                    ? new byte[0]
                    : entity.getContent().readNBytes(MAX_FAILURE_EVIDENCE_BYTES);
            Header contentType = response.getFirstHeader("Content-Type");
            return new HotspotFailureEvidencePayload(
                    bytes,
                    contentType == null ? "" : contentType.getValue()
            );
        } catch (Exception ignored) {
            return new HotspotFailureEvidencePayload(new byte[0], "");
        }
    }

    private HttpUriRequestBase buildHttpRequest(
            HotspotConfiguredRequest request,
            URI uri,
            String method,
            String body,
            String contentType
    ) {
        HttpUriRequestBase builder = new HttpUriRequestBase(method, uri);
        builder.setConfig(RequestConfig.custom()
                .setConnectionRequestTimeout(Timeout.ofMilliseconds(connectionRequestTimeoutMillis))
                .setResponseTimeout(Timeout.ofMilliseconds(effectiveResponseTimeoutMillis(request, uri)))
                .setRedirectsEnabled(false)
                .setContentCompressionEnabled(true)
                .build());
        builder.setHeader("User-Agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 Chrome/124 Safari/537.36");
        builder.setHeader("Accept", "application/rss+xml, application/xml, text/xml, application/json, text/plain, */*");
        if ("POST".equals(method)) {
            String requestContentType = JsonPayloads.blankDefault(contentType, "application/json; charset=utf-8");
            builder.setEntity(new StringEntity(
                    JsonPayloads.valueOrEmpty(body),
                    parseContentType(requestContentType)
            ));
            builder.setHeader("Content-Type", requestContentType);
        }
        if (!JsonPayloads.text(request.referer()).isBlank()) {
            builder.setHeader("Referer", request.referer());
        }
        applyConfiguredHeaders(builder, request.headers());
        applyRuntimeHeaders(builder, request.runtimeHeaders());
        return builder;
    }

    private int effectiveResponseTimeoutMillis(HotspotConfiguredRequest request, URI uri) {
        if (request == null
                || !matchesTrustedPrivateNetworkOrigin(uri, request.trustedPrivateNetworkOrigin())
                || request.trustedProviderResponseTimeoutMillis() <= 0) {
            return responseTimeoutMillis;
        }
        return request.trustedProviderResponseTimeoutMillis();
    }

    private ContentType parseContentType(String contentType) {
        try {
            return ContentType.parseLenient(JsonPayloads.blankDefault(
                    contentType,
                    "application/json; charset=utf-8"
            ));
        } catch (Exception ignored) {
            return ContentType.create("application/json", StandardCharsets.UTF_8);
        }
    }

    private URI validateExternalFetchUri(String url, String trustedPrivateNetworkOrigin) {
        URI uri = URI.create(JsonPayloads.valueOrEmpty(url).trim());
        String scheme = JsonPayloads.valueOrEmpty(uri.getScheme()).toLowerCase(Locale.ROOT);
        if (!"http".equals(scheme) && !"https".equals(scheme)) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道 URL 只允许 http/https");
        }
        String host = JsonPayloads.valueOrEmpty(uri.getHost()).trim();
        if (host.isBlank()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道 URL 缺少 host");
        }
        if (!allowPrivateNetwork
                && resolvesToBlockedAddress(host)
                && !matchesTrustedPrivateNetworkOrigin(uri, trustedPrivateNetworkOrigin)) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道 URL 指向内网或本机地址");
        }
        return uri;
    }

    private boolean matchesTrustedPrivateNetworkOrigin(URI uri, String trustedPrivateNetworkOrigin) {
        String trustedOrigin = JsonPayloads.text(trustedPrivateNetworkOrigin);
        if (uri == null || trustedOrigin.isBlank()) {
            return false;
        }
        try {
            URI trustedUri = URI.create(trustedOrigin);
            return normalizedScheme(uri).equals(normalizedScheme(trustedUri))
                    && normalizedHost(uri).equals(normalizedHost(trustedUri))
                    && effectivePort(uri) == effectivePort(trustedUri);
        } catch (Exception ignored) {
            return false;
        }
    }

    private String normalizedScheme(URI uri) {
        return JsonPayloads.valueOrEmpty(uri == null ? "" : uri.getScheme())
                .strip()
                .toLowerCase(Locale.ROOT);
    }

    private String normalizedHost(URI uri) {
        return JsonPayloads.valueOrEmpty(uri == null ? "" : uri.getHost())
                .strip()
                .replaceAll("\\.$", "")
                .toLowerCase(Locale.ROOT);
    }

    private int effectivePort(URI uri) {
        if (uri == null) {
            return -1;
        }
        if (uri.getPort() > 0) {
            return uri.getPort();
        }
        return switch (normalizedScheme(uri)) {
            case "http" -> 80;
            case "https" -> 443;
            default -> -1;
        };
    }

    private boolean resolvesToBlockedAddress(String host) {
        try {
            String lookupHost = host;
            if (lookupHost.startsWith("[") && lookupHost.endsWith("]")) {
                lookupHost = lookupHost.substring(1, lookupHost.length() - 1);
            }
            boolean allowFakeIpForHost = allowFakeIpNetwork && !isIpLiteralHost(lookupHost);
            for (InetAddress address : dnsResolver.resolve(lookupHost)) {
                if (isBlockedNetworkAddress(address, allowFakeIpForHost)) {
                    return true;
                }
            }
            return false;
        } catch (Exception ex) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道 URL host 解析失败");
        }
    }

    static boolean isBlockedNetworkAddress(InetAddress address, boolean allowFakeIpNetwork) {
        if (address == null) {
            return true;
        }
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }
        byte[] bytes = address.getAddress();
        if (bytes.length == 4) {
            int first = bytes[0] & 0xff;
            int second = bytes[1] & 0xff;
            return first == 0
                    || (first == 100 && second >= 64 && second <= 127)
                    || (first == 192 && second == 0)
                    || (!allowFakeIpNetwork && first == 198 && (second == 18 || second == 19));
        }
        return bytes.length == 16 && (bytes[0] & 0xfe) == 0xfc;
    }

    static boolean isIpLiteralHost(String host) {
        String value = JsonPayloads.valueOrEmpty(host).strip();
        if (value.startsWith("[") && value.endsWith("]")) {
            value = value.substring(1, value.length() - 1);
        }
        return value.contains(":") || value.matches("\\d+\\.\\d+\\.\\d+\\.\\d+");
    }

    private boolean isRedirectStatus(int statusCode) {
        return statusCode == 301 || statusCode == 302 || statusCode == 303 || statusCode == 307 || statusCode == 308;
    }

    private byte[] readBoundedBody(InputStream body, int maxResponseBytes) throws Exception {
        if (body == null) {
            return new byte[0];
        }
        int safeMaxBytes = Math.max(1, maxResponseBytes);
        try (InputStream input = body) {
            byte[] bytes = input.readNBytes(safeMaxBytes + 1);
            if (bytes.length > safeMaxBytes) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道响应体过大");
            }
            return bytes;
        }
    }

    private void assertContentLengthSupported(String contentLength, int maxResponseBytes) {
        String value = JsonPayloads.valueOrEmpty(contentLength).trim();
        if (value.isBlank()) {
            return;
        }
        try {
            if (Long.parseLong(value) > Math.max(1, maxResponseBytes)) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点渠道响应体过大");
            }
        } catch (NumberFormatException ignored) {
            // 非标准 Content-Length 不作为失败原因，最终仍按实际 body 大小兜底。
        }
    }

    private String requireResponseBody(String body) {
        String text = JsonPayloads.valueOrEmpty(body);
        if (text.strip().isBlank()) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
        }
        return text;
    }

    private record HttpRuntime(
            CloseableHttpClient httpClient,
            CloseableHttpClient directHttpClient,
            DnsResolver dnsResolver,
            TaskScheduler requestTimeoutScheduler,
            Runnable requestTimeoutSchedulerCloseAction,
            int connectionRequestTimeoutMillis,
            int responseTimeoutMillis,
            int requestTimeoutMillis
    ) {
    }

    private long elapsedMillis(long startedNanos) {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    private Map<String, List<String>> responseHeaders(Header[] headers) {
        if (headers == null || headers.length == 0) {
            return Map.of();
        }
        LinkedHashMap<String, List<String>> result = new LinkedHashMap<>();
        for (Header header : headers) {
            if (header == null || header.getName() == null) {
                continue;
            }
            result.computeIfAbsent(header.getName(), ignored -> new ArrayList<>())
                    .add(JsonPayloads.valueOrEmpty(header.getValue()));
        }
        return result;
    }

    static int retryAfterSeconds(String retryAfter, Instant now) {
        String value = JsonPayloads.valueOrEmpty(retryAfter).strip();
        if (value.isBlank()) {
            return 0;
        }
        try {
            long seconds = Long.parseLong(value);
            return validRetryAfterSeconds(seconds);
        } catch (NumberFormatException ignored) {
            try {
                Instant retryAt = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME).toInstant();
                Instant reference = now == null ? Instant.now() : now;
                return validRetryAfterSeconds(retryAt.getEpochSecond() - reference.getEpochSecond());
            } catch (DateTimeParseException ignoredDate) {
                return 0;
            }
        }
    }

    private static int validRetryAfterSeconds(long seconds) {
        if (seconds <= 0L || seconds > MAX_RETRY_AFTER_SECONDS) {
            return 0;
        }
        return (int) seconds;
    }

    private String firstHeaderValue(Map<String, List<String>> headers, String name) {
        String target = JsonPayloads.valueOrEmpty(name).strip();
        if (target.isBlank() || headers == null || headers.isEmpty()) {
            return "";
        }
        for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
            if (target.equalsIgnoreCase(JsonPayloads.valueOrEmpty(entry.getKey()).strip())
                    && entry.getValue() != null
                    && !entry.getValue().isEmpty()) {
                return JsonPayloads.valueOrEmpty(entry.getValue().getFirst()).strip();
            }
        }
        return "";
    }

    private void applyConfiguredHeaders(HttpUriRequestBase builder, Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return;
        }
        headers.forEach((name, value) -> {
            String cleanName = JsonPayloads.valueOrEmpty(name).strip();
            String cleanValue = JsonPayloads.valueOrEmpty(value).strip();
            if (!cleanName.isBlank() && !cleanValue.isBlank()
                    && HotspotConfiguredHeaderPolicy.isAllowedPublicRequestHeader(cleanName)) {
                builder.setHeader(cleanName, cleanValue);
            }
        });
    }

    private void applyRuntimeHeaders(HttpUriRequestBase builder, Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return;
        }
        headers.forEach((name, value) -> {
            String cleanName = JsonPayloads.valueOrEmpty(name).strip();
            String cleanValue = JsonPayloads.valueOrEmpty(value).strip();
            if (!cleanName.isBlank() && !cleanValue.isBlank()
                    && HotspotConfiguredHeaderPolicy.isAllowedRuntimeRequestHeader(cleanName)) {
                builder.setHeader(cleanName, cleanValue);
            }
        });
    }

    @PreDestroy
    void closeHttpRuntime() {
        requestTimeoutSchedulerCloseAction.run();
        closeHttpClient(httpClient);
        if (directHttpClient != httpClient) {
            closeHttpClient(directHttpClient);
        }
    }

    private void closeHttpClient(CloseableHttpClient client) {
        try {
            client.close();
        } catch (Exception ignored) {
            // Spring 容器关闭时尽力释放连接池，不覆盖主关闭流程。
        }
    }

}
