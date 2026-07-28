package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.common.util.RegistrableDomainNames;
import com.pip.studio.module.external.hotspot.config.HotspotFetchProperties;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchedItem;
import com.pip.studio.module.inspiration.service.channel.HotspotSubscriptionProviderProperties;
import com.pip.studio.module.inspiration.service.collect.HotspotBuiltinAdapterService;
import com.pip.studio.module.inspiration.service.collect.HotspotSourceFetchService;

import java.io.BufferedWriter;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletionService;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorCompletionService;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * 基于工作簿或系统目录基线执行受控 Live Probe。已入库渠道使用真实数据库配置
 * 调用生产采集服务，其他 RSS 目标使用固定来源直接验证。该运行器只写脱敏诊断，
 * 不保存响应体、凭据或私有内容。
 */
final class HotspotInventoryLiveProbeRunner {

    static final String SCHEMA_VERSION = "hotspot-live-probe-result-v2";
    static final String VALIDATION_ENVIRONMENT = "production-fetch-runtime-v2";
    private static final Set<String> FINAL_STATUSES = Set.of(
            "PASS",
            "PASS_WITH_FALLBACK",
            "REQUIRES_CONFIGURATION",
            "REQUIRES_AUTH",
            "NETWORK_RESTRICTED",
            "ANTI_BOT_RESTRICTED",
            "UPSTREAM_EMPTY",
            "UPSTREAM_UNAVAILABLE",
            "REFERENCE_OBSOLETE",
            "COMPLIANCE_BLOCKED",
            "UNSUPPORTED",
            "COLLECTOR_DEFECT"
    );
    private static final Pattern SENSITIVE_QUERY_VALUE = Pattern.compile(
            "(?i)(token|api[_-]?key|secret|password|cookie|authorization)=([^&\\s]+)"
    );
    private static final Pattern URL_TEMPLATE_PLACEHOLDER = Pattern.compile("\\{[^{}]+}");
    private static final Pattern ROUTE_NAMED_PARAMETER = Pattern.compile(
            ":[A-Za-z][A-Za-z0-9_-]*(?:\\{[^}]*})?\\??"
    );
    private static final Pattern INTERPOLATED_ROUTE_PARAMETER = Pattern.compile(
            ":\\$\\{(?:parameter\\.)?[A-Za-z][A-Za-z0-9_.-]*}(\\?)?",
            Pattern.CASE_INSENSITIVE
    );
    private static final int MAX_MESSAGE_LENGTH = 500;
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper();

    private final ProbeFetcher probeFetcher;

    HotspotInventoryLiveProbeRunner(ProbeFetcher probeFetcher) {
        this.probeFetcher = probeFetcher;
    }

    RunSummary run(RunConfig config) throws Exception {
        RunConfig safeConfig = config.validated();
        List<ProbeTarget> allTargets = loadTargets(safeConfig.baselinePath());
        String workbookHash = workbookHash(allTargets);
        repairTrailingPartialLine(safeConfig.outputPath());
        Set<String> inventoryKeys = allTargets.stream()
                .map(ProbeTarget::inventoryKey)
                .filter(key -> !key.isBlank())
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        Set<String> missingTargetKeys = new HashSet<>(safeConfig.targetKeys());
        missingTargetKeys.removeAll(inventoryKeys);
        if (!missingTargetKeys.isEmpty()) {
            throw new IllegalArgumentException("target inventory key does not exist: " + missingTargetKeys);
        }
        Set<String> completedKeys = completedKeys(
                safeConfig.outputPath(),
                workbookHash,
                safeConfig.retryStatuses()
        ).stream()
                .filter(inventoryKeys::contains)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        List<ProbeTarget> pendingTargets = roundRobinByDomain(allTargets.stream()
                .filter(target -> target.executable(safeConfig.feedProviderBaseUrl())
                        || safeConfig.targetKeys().contains(target.inventoryKey()))
                .filter(target -> safeConfig.targetKeys().isEmpty()
                        || safeConfig.targetKeys().contains(target.inventoryKey()))
                .filter(target -> !completedKeys.contains(target.inventoryKey()))
                .limit(safeConfig.maxChannels() <= 0 ? Long.MAX_VALUE : safeConfig.maxChannels())
                .toList());
        if (pendingTargets.isEmpty()) {
            return new RunSummary(
                    allTargets.size(),
                    completedKeys.size(),
                    0,
                    0,
                    0,
                    0,
                    Files.exists(safeConfig.stopFile())
            );
        }

        Files.createDirectories(safeConfig.outputPath().toAbsolutePath().getParent());
        ExecutorService executor = Executors.newFixedThreadPool(
                safeConfig.globalConcurrency(),
                runnable -> {
                    Thread thread = new Thread(runnable);
                    thread.setName("hotspot-live-probe-" + THREAD_SEQUENCE.incrementAndGet());
                    thread.setDaemon(false);
                    return thread;
                }
        );
        CompletionService<ProbeResult> completionService = new ExecutorCompletionService<>(executor);
        DomainGate domainGate = new DomainGate(
                safeConfig.perDomainConcurrency(),
                safeConfig.perDomainStartIntervalMillis()
        );
        int submitted = 0;
        int completed = 0;
        int passed = 0;
        int failed = 0;
        int inFlight = 0;
        int cursor = 0;
        boolean stopped = false;
        try (BufferedWriter output = Files.newBufferedWriter(
                safeConfig.outputPath(),
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.APPEND
        )) {
            while (cursor < pendingTargets.size() || inFlight > 0) {
                while (!stopped
                        && cursor < pendingTargets.size()
                        && inFlight < safeConfig.globalConcurrency()) {
                    if (Files.exists(safeConfig.stopFile())) {
                        stopped = true;
                        break;
                    }
                    ProbeTarget target = pendingTargets.get(cursor++);
                    completionService.submit(probeTask(target, workbookHash, safeConfig, domainGate));
                    submitted++;
                    inFlight++;
                }
                if (inFlight <= 0) {
                    break;
                }
                ProbeResult result = completionService.take().get();
                inFlight--;
                completed++;
                if ("PASS".equals(result.status()) || "PASS_WITH_FALLBACK".equals(result.status())) {
                    passed++;
                } else {
                    failed++;
                }
                output.write(OBJECT_MAPPER.writeValueAsString(result));
                output.newLine();
                output.flush();
            }
        } finally {
            executor.shutdown();
            if (!executor.awaitTermination(30, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(10, TimeUnit.SECONDS);
            }
        }
        return new RunSummary(
                allTargets.size(),
                completedKeys.size(),
                submitted,
                completed,
                passed,
                failed,
                stopped
        );
    }

    private Callable<ProbeResult> probeTask(
            ProbeTarget target,
            String workbookHash,
            RunConfig config,
            DomainGate domainGate
    ) {
        return () -> {
            long startedNanos = System.nanoTime();
            String startedAt = Instant.now().toString();
            ProbeMetadata metadata = probeFetcher.metadata(target);
            try (DomainGate.Lease ignored = domainGate.acquire(metadata.registrableDomain())) {
                ProbeAttempt attempt = probeFetcher.fetch(target, config.itemLimit());
                return successfulResult(
                        workbookHash,
                        target,
                        metadata,
                        attempt,
                        startedAt,
                        elapsedMillis(startedNanos)
                );
            } catch (HotspotFetchEvidenceException ex) {
                return failedResult(
                        workbookHash,
                        target,
                        metadata,
                        ex.statusCode(),
                        ex.codeInt(),
                        ex.getMessage(),
                        ex,
                        startedAt,
                        elapsedMillis(startedNanos)
                );
            } catch (HotspotUpstreamRateLimitException ex) {
                return failedResult(
                        workbookHash,
                        target,
                        metadata,
                        ex.statusCode(),
                        Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode(),
                        ex.getMessage(),
                        ex,
                        startedAt,
                        elapsedMillis(startedNanos)
                );
            } catch (BusinessException ex) {
                return failedResult(
                        workbookHash,
                        target,
                        metadata,
                        0,
                        ex.getCodeInt() == null ? Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode() : ex.getCodeInt(),
                        ex.getMessage(),
                        ex,
                        startedAt,
                        elapsedMillis(startedNanos)
                );
            } catch (Exception ex) {
                return failedResult(
                        workbookHash,
                        target,
                        metadata,
                        0,
                        Code.HOTSPOT_REFRESH_FAILED.getCode(),
                        ex.getMessage(),
                        ex,
                        startedAt,
                        elapsedMillis(startedNanos)
                );
            }
        };
    }

    private ProbeResult successfulResult(
            String workbookHash,
            ProbeTarget target,
            ProbeMetadata metadata,
            ProbeAttempt attempt,
            String startedAt,
            long latencyMillis
    ) {
        ProbeAttempt safeAttempt = attempt == null
                ? new ProbeAttempt(0, 0, false, false, "", "empty probe attempt")
                : attempt;
        String status;
        String reasonCode;
        if (safeAttempt.itemCount() > 0) {
            status = safeAttempt.partial() ? "PASS_WITH_FALLBACK" : "PASS";
            reasonCode = safeAttempt.partial() ? "items_parsed_with_fallback" : "items_parsed";
        } else if (safeAttempt.notModified()) {
            status = "PASS_WITH_FALLBACK";
            reasonCode = "not_modified";
        } else if (!safeAttempt.errorCode().isBlank()) {
            FailureClassification classification = classifyFailure(
                    safeAttempt.statusCode(),
                    parseInt(safeAttempt.errorCode()),
                    safeAttempt.message(),
                    null
            );
            status = classification.status();
            reasonCode = classification.reasonCode();
        } else {
            status = "UPSTREAM_EMPTY";
            reasonCode = "no_usable_items";
        }
        return result(
                workbookHash,
                target,
                metadata,
                status,
                reasonCode,
                safeAttempt.statusCode(),
                safeAttempt.itemCount(),
                latencyMillis,
                safeAttempt.errorCode(),
                safeAttempt.message(),
                safeAttempt.fieldCoverageJson(),
                safeAttempt.adapterVersion(),
                safeAttempt.configVersion(),
                safeAttempt.resolvedFeedUrl(),
                startedAt
        );
    }

    private ProbeResult failedResult(
            String workbookHash,
            ProbeTarget target,
            ProbeMetadata metadata,
            int statusCode,
            int errorCode,
            String message,
            Throwable error,
            String startedAt,
            long latencyMillis
    ) {
        FailureClassification classification = classifyFailure(statusCode, errorCode, message, error);
        String diagnosticMessage = JsonPayloads.valueOrEmpty(message) + throwableChain(error);
        return result(
                workbookHash,
                target,
                metadata,
                classification.status(),
                classification.reasonCode(),
                statusCode,
                0,
                latencyMillis,
                String.valueOf(errorCode),
                diagnosticMessage,
                "{}",
                "",
                "",
                "",
                startedAt
        );
    }

    private ProbeResult result(
            String workbookHash,
            ProbeTarget target,
            ProbeMetadata metadata,
            String status,
            String reasonCode,
            int statusCode,
            int itemCount,
            long latencyMillis,
            String errorCode,
            String message,
            String fieldCoverageJson,
            String adapterVersion,
            String configVersion,
            String resolvedFeedUrl,
            String startedAt
    ) {
        ProbeMetadata safeMetadata = metadata == null ? ProbeMetadata.direct(target) : metadata;
        return new ProbeResult(
                SCHEMA_VERSION,
                workbookHash,
                target.inventoryKey(),
                target.channelKind(),
                safeMetadata.actualMode(),
                safeMetadata.channelId(),
                safeMetadata.platformKey(),
                safeMetadata.channelKey(),
                safeMetadata.collectConfigHash(),
                safeMetadata.adapterCode(),
                safeMetadata.registrableDomain(),
                JsonPayloads.blankDefault(fieldCoverageJson, "{}"),
                JsonPayloads.text(adapterVersion),
                JsonPayloads.text(configVersion),
                sanitizeMessage(resolvedFeedUrl),
                status,
                reasonCode,
                Math.max(0, statusCode),
                Math.max(0, itemCount),
                Math.max(0L, latencyMillis),
                JsonPayloads.valueOrEmpty(errorCode).strip(),
                sanitizeMessage(message),
                VALIDATION_ENVIRONMENT,
                startedAt,
                Instant.now().toString()
        );
    }

    static FailureClassification classifyFailure(
            int statusCode,
            int errorCode,
            String message,
            Throwable error
    ) {
        if (statusCode == 401) {
            return new FailureClassification("REQUIRES_AUTH", "http_401");
        }
        if (statusCode == 403 || statusCode == 429) {
            return new FailureClassification(
                    "ANTI_BOT_RESTRICTED",
                    statusCode == 429 ? "http_429" : "http_403"
            );
        }
        if (statusCode == 404 || statusCode == 410) {
            return new FailureClassification("REFERENCE_OBSOLETE", "http_" + statusCode);
        }
        if (statusCode == 408 || statusCode == 425 || statusCode >= 500) {
            return new FailureClassification("UPSTREAM_UNAVAILABLE", "http_" + statusCode);
        }
        if (statusCode >= 400) {
            return new FailureClassification("REQUIRES_CONFIGURATION", "http_" + statusCode);
        }

        String detail = (JsonPayloads.valueOrEmpty(message)
                + " "
                + throwableChain(error)).toLowerCase(Locale.ROOT);
        if (detail.contains("business_status=404")
                || detail.contains("business_status=410")) {
            return new FailureClassification("REFERENCE_OBSOLETE", "upstream_business_not_found");
        }
        if (detail.contains("rss 来源未提供可用 feed")) {
            return new FailureClassification("REFERENCE_OBSOLETE", "feed_not_discoverable");
        }
        if (detail.contains("内网")
                || detail.contains("本机地址")
                || detail.contains("只允许 http/https")
                || detail.contains("robots.txt")) {
            return new FailureClassification("COMPLIANCE_BLOCKED", "fetch_policy_blocked");
        }
        if (detail.contains("validationinventorykey")
                || detail.contains("缺少真实数据库渠道配置")
                || detail.contains("采集模式不一致")) {
            return new FailureClassification("REQUIRES_CONFIGURATION", "database_channel_config_missing");
        }
        if (detail.contains("unknownhost")
                || detail.contains("connectexception")
                || detail.contains("connection refused")
                || detail.contains("timed out")
                || detail.contains("timeout")
                || detail.contains("超时")
                || detail.contains("ssl")
                || detail.contains("host 解析失败")
                || detail.contains("operation not permitted")) {
            return new FailureClassification("NETWORK_RESTRICTED", "network_unreachable");
        }
        if (errorCode == Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode()) {
            return new FailureClassification("UPSTREAM_EMPTY", "no_usable_items");
        }
        if (errorCode == Code.HOTSPOT_SOURCE_PARSE_FAILED.getCode()
                || detail.contains("解析失败")
                || detail.contains("parse")) {
            return new FailureClassification("COLLECTOR_DEFECT", "runtime_parse_failed");
        }
        if (error instanceof IllegalArgumentException
                || detail.contains("不支持")
                || detail.contains("unsupported")) {
            return new FailureClassification("UNSUPPORTED", "runtime_unsupported");
        }
        return new FailureClassification("UPSTREAM_UNAVAILABLE", "request_failed_without_status");
    }

    static ProductionProbeFetcher productionFetcher(RunConfig config) {
        HotspotFetchProperties properties = new HotspotFetchProperties();
        properties.setProxyHost(config.proxyHost());
        properties.setProxyPort(config.proxyPort());
        properties.setAllowFakeIpNetwork(config.allowFakeIpNetwork());
        properties.setMaxConnections(Math.max(config.globalConcurrency() * 2, 32));
        properties.setMaxConnectionsPerRoute(Math.max(config.perDomainConcurrency(), 2));
        properties.setConnectTimeoutMillis(positiveProperty(
                "hotspot.inventoryProbe.connectTimeoutMillis",
                properties.getConnectTimeoutMillis()
        ));
        properties.setResponseTimeoutMillis(positiveProperty(
                "hotspot.inventoryProbe.responseTimeoutMillis",
                properties.getResponseTimeoutMillis()
        ));
        properties.setRequestTimeoutMillis(positiveProperty(
                "hotspot.inventoryProbe.requestTimeoutMillis",
                properties.getRequestTimeoutMillis()
        ));
        Map<String, DatabaseChannelConfig> databaseChannels = loadDatabaseChannels();
        return new ProductionProbeFetcher(
                new HotspotFetchClient(properties),
                databaseChannels,
                config.feedProviderBaseUrl(),
                propertyOrEnvironment(
                        "hotspot.inventoryProbe.rssBridgeProviderBaseUrl",
                        "HOTSPOT_RSS_BRIDGE_BASE_URL",
                        ""
                )
        );
    }

    private static Map<String, DatabaseChannelConfig> loadDatabaseChannels() {
        String url = propertyOrEnvironment(
                "hotspot.inventoryProbe.dbUrl",
                "DB_URL",
                "jdbc:postgresql://localhost:15432/pip_studio"
        );
        String username = propertyOrEnvironment(
                "hotspot.inventoryProbe.dbUsername",
                "DB_USERNAME",
                "pip_studio"
        );
        String password = propertyOrEnvironment(
                "hotspot.inventoryProbe.dbPassword",
                "DB_PASSWORD",
                "pip_studio_dev"
        );
        String sql = """
                SELECT c.f_id AS channel_id,
                       p.f_platform_key AS platform_key,
                       c.f_channel_key AS channel_key,
                       c.f_channel_name AS channel_name,
                       c.f_collect_mode AS collect_mode,
                       c.f_adapter_code AS adapter_code,
                       c.f_source_url AS source_url,
                       c.f_home_url AS home_url,
                       c.f_config_hash AS config_hash,
                       c.f_config_json::text AS config_json,
                       c.f_source_kind AS source_kind,
                       c.f_hotlist_enabled AS hotlist_enabled,
                       c.f_subscription_enabled AS subscription_enabled,
                       COALESCE(NULLIF(c.f_region_override, ''), p.f_default_region, 'global') AS region,
                       COALESCE(NULLIF(c.f_language_override, ''), p.f_default_language, 'und') AS language,
                       COALESCE(NULLIF(c.f_timezone_override, ''), p.f_default_timezone, 'UTC') AS timezone,
                       validation_mapping.inventory_key
                FROM tb_inspiration_channel c
                JOIN tb_inspiration_platform p
                  ON p.f_id = c.f_platform_id
                 AND p.f_deleted = 0
                CROSS JOIN LATERAL (
                    SELECT DISTINCT candidate.inventory_key
                    FROM (
                        SELECT 'CHANNEL:' || c.f_id::text AS inventory_key
                        UNION ALL
                        SELECT c.f_meta_json ->> 'validationInventoryKey' AS inventory_key
                        UNION ALL
                        SELECT jsonb_array_elements_text(
                            CASE
                                WHEN jsonb_typeof(c.f_meta_json -> 'validationInventoryKeys') = 'array'
                                    THEN c.f_meta_json -> 'validationInventoryKeys'
                                ELSE '[]'::jsonb
                            END
                        )
                    ) candidate
                    WHERE COALESCE(candidate.inventory_key, '') <> ''
                ) validation_mapping
                WHERE c.f_deleted = 0
                ORDER BY c.f_id, validation_mapping.inventory_key
                """;
        Map<String, DatabaseChannelConfig> result = new LinkedHashMap<>();
        try {
            Class.forName("org.postgresql.Driver");
            try (Connection connection = DriverManager.getConnection(url, username, password);
                 Statement statement = connection.createStatement();
                 ResultSet rows = statement.executeQuery(sql)) {
                while (rows.next()) {
                    DatabaseChannelConfig channel = DatabaseChannelConfig.from(rows);
                    DatabaseChannelConfig duplicate = result.put(channel.inventoryKey(), channel);
                    if (duplicate != null) {
                        throw new IllegalStateException(
                                "duplicate validationInventoryKey in database: " + channel.inventoryKey()
                        );
                    }
                }
            }
        } catch (Exception ex) {
            throw new IllegalStateException("cannot load hotspot validation channels from database", ex);
        }
        return Map.copyOf(result);
    }

    private List<ProbeTarget> loadTargets(Path baselinePath) throws IOException {
        List<ProbeTarget> targets = new ArrayList<>();
        try (Stream<String> lines = Files.lines(baselinePath, StandardCharsets.UTF_8)) {
            int[] lineNumber = {0};
            lines.forEach(line -> {
                lineNumber[0]++;
                if (line.isBlank()) {
                    return;
                }
                try {
                    JsonNode root = OBJECT_MAPPER.readTree(line);
                    targets.add(ProbeTarget.from(root));
                } catch (Exception ex) {
                    throw new IllegalArgumentException(
                            "invalid baseline JSONL at line " + lineNumber[0],
                            ex
                    );
                }
            });
        }
        return targets;
    }

    private String workbookHash(List<ProbeTarget> targets) {
        Set<String> hashes = new HashSet<>();
        for (ProbeTarget target : targets) {
            if (!target.workbookHash().isBlank()) {
                hashes.add(target.workbookHash());
            }
        }
        if (hashes.size() != 1) {
            throw new IllegalArgumentException("baseline must contain exactly one workbook hash");
        }
        return hashes.iterator().next();
    }

    private Set<String> completedKeys(
            Path outputPath,
            String workbookHash,
            Set<String> retryStatuses
    ) throws IOException {
        if (!Files.exists(outputPath)) {
            return Set.of();
        }
        Map<String, String> latestStatuses = new LinkedHashMap<>();
        try (Stream<String> lines = Files.lines(outputPath, StandardCharsets.UTF_8)) {
            lines.filter(line -> !line.isBlank()).forEach(line -> {
                try {
                    JsonNode root = OBJECT_MAPPER.readTree(line);
                    if (workbookHash.equals(text(root, "workbookHash"))
                            && FINAL_STATUSES.contains(text(root, "status"))) {
                        latestStatuses.put(text(root, "inventoryKey"), text(root, "status"));
                    }
                } catch (Exception ex) {
                    throw new IllegalArgumentException("invalid live probe result JSONL", ex);
                }
            });
        }
        Set<String> retries = retryStatuses == null ? Set.of() : retryStatuses;
        Set<String> completed = new HashSet<>();
        latestStatuses.forEach((key, status) -> {
            if (!retries.contains(status)) {
                completed.add(key);
            }
        });
        completed.remove("");
        return Set.copyOf(completed);
    }

    private void repairTrailingPartialLine(Path outputPath) throws IOException {
        if (!Files.exists(outputPath) || Files.size(outputPath) <= 0L) {
            return;
        }
        byte[] bytes = Files.readAllBytes(outputPath);
        if (bytes.length == 0 || bytes[bytes.length - 1] == '\n') {
            return;
        }
        int lastNewline = -1;
        for (int index = bytes.length - 1; index >= 0; index--) {
            if (bytes[index] == '\n') {
                lastNewline = index;
                break;
            }
        }
        try (FileChannel channel = FileChannel.open(outputPath, StandardOpenOption.WRITE)) {
            channel.truncate(lastNewline + 1L);
            channel.force(true);
        }
    }

    private List<ProbeTarget> roundRobinByDomain(List<ProbeTarget> targets) {
        Map<String, ArrayDeque<ProbeTarget>> grouped = new LinkedHashMap<>();
        targets.stream()
                .sorted(Comparator.comparing((ProbeTarget target) -> target.registrableDomain())
                        .thenComparing(ProbeTarget::inventoryKey))
                .forEach(target -> grouped
                        .computeIfAbsent(target.registrableDomain(), ignored -> new ArrayDeque<>())
                        .add(target));
        List<String> domains = new ArrayList<>(grouped.keySet());
        List<ProbeTarget> result = new ArrayList<>(targets.size());
        boolean remaining = true;
        while (remaining) {
            remaining = false;
            for (String domain : domains) {
                ProbeTarget target = grouped.get(domain).pollFirst();
                if (target != null) {
                    result.add(target);
                    remaining = true;
                }
            }
        }
        return result;
    }

    private static String throwableChain(Throwable error) {
        StringBuilder result = new StringBuilder();
        Throwable current = error;
        int depth = 0;
        while (current != null && depth < 5) {
            result.append(' ')
                    .append(current.getClass().getSimpleName())
                    .append(':')
                    .append(JsonPayloads.valueOrEmpty(current.getMessage()));
            current = current.getCause();
            depth++;
        }
        return result.toString();
    }

    private static String sanitizeMessage(String message) {
        String result = JsonPayloads.valueOrEmpty(message)
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replace('\t', ' ')
                .strip();
        result = SENSITIVE_QUERY_VALUE.matcher(result).replaceAll("$1=<redacted>");
        if (result.length() > MAX_MESSAGE_LENGTH) {
            return result.substring(0, MAX_MESSAGE_LENGTH);
        }
        return result;
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(JsonPayloads.valueOrEmpty(value).strip());
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    private static long elapsedMillis(long startedNanos) {
        return Math.max(0L, (System.nanoTime() - startedNanos) / 1_000_000L);
    }

    private static String text(JsonNode root, String field) {
        return JsonPayloads.nodeText(root == null ? null : root.get(field));
    }

    private static String fixedProviderRoute(JsonNode root) {
        if (root == null) {
            return "";
        }
        String directoryType = text(root, "directoryType");
        if ("参数模板".equals(directoryType) || "Feed目录".equals(directoryType)) {
            JsonNode compilation = root.get("templateCompilation");
            if (compilation == null || !compilation.path("compiled").asBoolean(false)) {
                return "";
            }
            JsonNode requiredParameters = compilation.get("requiredParameters");
            if (requiredParameters != null
                    && requiredParameters.isArray()
                    && !requiredParameters.isEmpty()) {
                return "";
            }
            return renderZeroInputProviderRoute(text(compilation, "route"));
        }
        if (!"固定频道".equals(directoryType)) {
            return "";
        }
        JsonNode candidates = root.get("sourceCandidates");
        if (candidates == null || !candidates.isArray()) {
            return "";
        }
        for (JsonNode candidateNode : candidates) {
            String candidate = JsonPayloads.nodeText(candidateNode).strip();
            if (candidate.startsWith("/")
                    && !candidate.contains("*")
                    && !URL_TEMPLATE_PLACEHOLDER.matcher(candidate).find()
                    && !ROUTE_NAMED_PARAMETER.matcher(candidate).find()) {
                return candidate;
            }
        }
        return "";
    }

    private static String renderZeroInputProviderRoute(String routeTemplate) {
        String route = JsonPayloads.text(routeTemplate);
        if (!route.startsWith("/") || route.contains("*") || URL_TEMPLATE_PLACEHOLDER.matcher(route).find()) {
            return "";
        }
        java.util.regex.Matcher interpolated = INTERPOLATED_ROUTE_PARAMETER.matcher(route);
        StringBuffer withoutInterpolated = new StringBuffer();
        while (interpolated.find()) {
            if (interpolated.group(1) == null) {
                return "";
            }
            interpolated.appendReplacement(withoutInterpolated, "");
        }
        interpolated.appendTail(withoutInterpolated);

        java.util.regex.Matcher named = ROUTE_NAMED_PARAMETER.matcher(withoutInterpolated);
        StringBuffer rendered = new StringBuffer();
        while (named.find()) {
            if (!named.group().endsWith("?")) {
                return "";
            }
            named.appendReplacement(rendered, "");
        }
        named.appendTail(rendered);
        String result = rendered.toString().replaceAll("/{2,}", "/");
        if (result.length() > 1 && result.endsWith("/")) {
            result = result.substring(0, result.length() - 1);
        }
        return result;
    }

    private static int positiveProperty(String key, int fallback) {
        try {
            return Math.max(1, Integer.parseInt(System.getProperty(key, String.valueOf(fallback))));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static int nonNegativeProperty(String key, int fallback) {
        try {
            return Math.max(0, Integer.parseInt(System.getProperty(key, String.valueOf(fallback))));
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    private static String propertyOrEnvironment(String property, String environment, String fallback) {
        String value = System.getProperty(property, "");
        if (value.isBlank()) {
            value = System.getenv(environment);
        }
        return value == null || value.isBlank() ? fallback : value.strip();
    }

    private static Set<String> statusSetProperty(String key) {
        return stringSetProperty(key).stream()
                .map(value -> value.toUpperCase(Locale.ROOT))
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
    }

    private static Set<String> stringSetProperty(String key) {
        String raw = System.getProperty(key, "");
        if (raw == null || raw.isBlank()) {
            return Set.of();
        }
        Set<String> result = new HashSet<>();
        for (String value : raw.split(",")) {
            String item = JsonPayloads.valueOrEmpty(value).strip();
            if (!item.isBlank()) {
                result.add(item);
            }
        }
        return Set.copyOf(result);
    }

    private static Path discoverBaseline(Path projectRoot) {
        Path verificationRoot = projectRoot.resolve(
                "docs/product-planning/data/hotspot-reference-coverage/verification"
        );
        try (Stream<Path> paths = Files.walk(verificationRoot, 2)) {
            return paths
                    .filter(path -> path.getFileName().toString().equals("channel-verification.jsonl"))
                    .max(Comparator.comparingLong(path -> path.toFile().lastModified()))
                    .orElseThrow(() -> new IllegalStateException(
                            "channel-verification.jsonl not found under " + verificationRoot
                    ));
        } catch (IOException ex) {
            throw new IllegalStateException("cannot discover channel verification baseline", ex);
        }
    }

    interface ProbeFetcher extends AutoCloseable {

        ProbeAttempt fetch(ProbeTarget target, int itemLimit) throws Exception;

        default ProbeMetadata metadata(ProbeTarget target) {
            return ProbeMetadata.direct(target);
        }

        @Override
        default void close() {
        }
    }

    static final class ProductionProbeFetcher implements ProbeFetcher {

        private final HotspotFetchClient client;
        private final HotspotSourceFetchService sourceFetchService;
        private final HotspotBuiltinAdapterService builtinAdapterService;
        private final Map<String, DatabaseChannelConfig> databaseChannels;
        private final String feedProviderBaseUrl;
        private final HotspotSubscriptionProviderProperties providerProperties;

        ProductionProbeFetcher(
                HotspotFetchClient client,
                Map<String, DatabaseChannelConfig> databaseChannels
        ) {
            this(client, databaseChannels, "");
        }

        ProductionProbeFetcher(
                HotspotFetchClient client,
                Map<String, DatabaseChannelConfig> databaseChannels,
                String feedProviderBaseUrl
        ) {
            this(client, databaseChannels, feedProviderBaseUrl, "");
        }

        ProductionProbeFetcher(
                HotspotFetchClient client,
                Map<String, DatabaseChannelConfig> databaseChannels,
                String feedProviderBaseUrl,
                String rssBridgeProviderBaseUrl
        ) {
            this.client = client;
            this.providerProperties = new HotspotSubscriptionProviderProperties();
            this.providerProperties.setRsshubBaseUrl(feedProviderBaseUrl);
            this.providerProperties.setRssBridgeBaseUrl(rssBridgeProviderBaseUrl);
            this.providerProperties.setResponseTimeoutMillis(positiveProperty(
                    "hotspot.inventoryProbe.providerResponseTimeoutMillis",
                    this.providerProperties.getResponseTimeoutMillis()
            ));
            this.providerProperties.setRequestTimeoutMillis(positiveProperty(
                    "hotspot.inventoryProbe.providerRequestTimeoutMillis",
                    this.providerProperties.getRequestTimeoutMillis()
            ));
            this.sourceFetchService = new HotspotSourceFetchService(client, providerProperties);
            this.builtinAdapterService = new HotspotBuiltinAdapterService(sourceFetchService);
            this.databaseChannels = databaseChannels == null ? Map.of() : Map.copyOf(databaseChannels);
            this.feedProviderBaseUrl = JsonPayloads.text(feedProviderBaseUrl);
        }

        @Override
        public ProbeMetadata metadata(ProbeTarget target) {
            DatabaseChannelConfig configured = databaseChannels.get(target.inventoryKey());
            return configured == null
                    ? ProbeMetadata.direct(target, target.resolvedFeedUrl(feedProviderBaseUrl))
                    : configured.metadata(providerProperties.resolveRuntimeConfig(configured.configJson()));
        }

        @Override
        public ProbeAttempt fetch(ProbeTarget target, int itemLimit) {
            DatabaseChannelConfig configured = databaseChannels.get(target.inventoryKey());
            if (configured != null) {
                return fetchConfigured(target, configured, itemLimit);
            }
            String resolvedFeedUrl = target.resolvedFeedUrl(feedProviderBaseUrl);
            if (!target.rssTarget() || resolvedFeedUrl.isBlank()) {
                throw new BusinessException(
                        Code.HOTSPOT_SOURCE_REQUEST_FAILED,
                        "热点验证目标缺少真实数据库渠道配置或Feed Provider实例 validationInventoryKey="
                                + target.inventoryKey()
                );
            }
            com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO channel =
                    new com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO(
                    target.inventoryKey(),
                    target.channelName(),
                    "rss",
                    resolvedFeedUrl,
                    JsonPayloads.toJsonString(Map.of(
                            "feedUrl", resolvedFeedUrl,
                            "sourceName", target.channelName()
                    )),
                    target.platformKey(),
                    target.channelKey(),
                    HotspotFetchedItem.COLLECTION_MODE_HOT_LIST,
                    "",
                    "",
                    "",
                    "",
                    itemLimit,
                    ""
            );
            com.pip.studio.module.inspiration.model.dto.HotspotFetchResult result =
                    sourceFetchService.fetchResult(channel, itemLimit);
            return new ProbeAttempt(
                    result.statusCode(),
                    result.items().size(),
                    result.partial(),
                    result.notModified(),
                    result.errorCode(),
                    result.errorMessage(),
                    fieldCoverage(result),
                    result.adapterVersion(),
                    result.configVersion(),
                    resolvedFeedUrl(result)
            );
        }

        private ProbeAttempt fetchConfigured(
                ProbeTarget target,
                DatabaseChannelConfig configured,
                int itemLimit
        ) {
            com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO channel =
                    configured.toFetchChannel(itemLimit);
            com.pip.studio.module.inspiration.model.dto.HotspotFetchResult result =
                    "adapter".equals(configured.collectMode())
                            ? builtinAdapterService.fetchResult(configured.adapterCode(), channel, itemLimit)
                            : sourceFetchService.fetchResult(channel, itemLimit);
            return new ProbeAttempt(
                    result.statusCode(),
                    result.items().size(),
                    result.partial(),
                    result.notModified(),
                    result.errorCode(),
                    result.errorMessage(),
                    fieldCoverage(result),
                    result.adapterVersion(),
                    result.configVersion(),
                    resolvedFeedUrl(result)
            );
        }

        private String resolvedFeedUrl(
                com.pip.studio.module.inspiration.model.dto.HotspotFetchResult result
        ) {
            return result == null
                    ? ""
                    : JsonPayloads.textField(
                    JsonPayloads.parseJson(result.diagnosticJson()),
                    "resolvedFeedUrl"
            );
        }

        private String fieldCoverage(
                com.pip.studio.module.inspiration.model.dto.HotspotFetchResult result
        ) {
            if (result == null) {
                return "{}";
            }
            JsonNode resultCoverage = JsonPayloads.parseJson(result.fieldCoverageJson());
            if (resultCoverage.isObject() && resultCoverage.size() > 0) {
                return JsonPayloads.toJsonString(resultCoverage);
            }
            Map<String, Integer> coveredCounts = new LinkedHashMap<>();
            for (HotspotFetchedItem item : result.items()) {
                if (item == null) {
                    continue;
                }
                JsonNode itemCoverage = JsonPayloads.parseJson(item.fieldCoverageJson());
                itemCoverage.fields().forEachRemaining(field -> {
                    if (!STANDARD_COVERAGE_FIELDS.contains(field.getKey())
                            && field.getValue().asBoolean(false)) {
                        coveredCounts.merge(field.getKey(), 1, Integer::sum);
                    }
                });
                incrementCoverage(
                        coveredCounts,
                        "title",
                        itemCoverage.path("title").asBoolean(!JsonPayloads.text(item.title()).isBlank())
                );
                incrementCoverage(
                        coveredCounts,
                        "url",
                        itemCoverage.path("url").asBoolean(
                                !firstNotBlank(item.url(), item.canonicalUrl(), item.finalUrl()).isBlank()
                        )
                );
                incrementCoverage(
                        coveredCounts,
                        "cover",
                        itemCoverage.path("cover").asBoolean(!JsonPayloads.text(item.imageUrl()).isBlank())
                );
                incrementCoverage(
                        coveredCounts,
                        "publishedAt",
                        itemCoverage.path("publishedAt").asBoolean(!JsonPayloads.text(item.publishedAt()).isBlank())
                );
                incrementCoverage(
                        coveredCounts,
                        "metric",
                        itemCoverage.path("metric").asBoolean(item.rawHeatValue() > 0D)
                );
                incrementCoverage(
                        coveredCounts,
                        "rank",
                        itemCoverage.path("rank").asBoolean(item.rankNo() > 0)
                );
                incrementCoverage(
                        coveredCounts,
                        "externalId",
                        itemCoverage.path("externalId").asBoolean(
                                !firstNotBlank(item.externalId(), item.sourceItemKey()).isBlank()
                        )
                );
            }
            if (coveredCounts.isEmpty()) {
                return "{}";
            }
            Map<String, Object> summary = new LinkedHashMap<>();
            summary.put("sampleCount", result.items().size());
            summary.put("coveredCounts", coveredCounts);
            return JsonPayloads.toJsonString(summary);
        }

        private void incrementCoverage(Map<String, Integer> counts, String field, boolean covered) {
            if (covered) {
                counts.merge(field, 1, Integer::sum);
            }
        }

        @Override
        public void close() {
            client.closeHttpRuntime();
        }
    }

    record RunConfig(
            Path baselinePath,
            Path outputPath,
            Path stopFile,
            int globalConcurrency,
            int perDomainConcurrency,
            long perDomainStartIntervalMillis,
            int maxChannels,
            int itemLimit,
            String proxyHost,
            int proxyPort,
            boolean allowFakeIpNetwork,
            String feedProviderBaseUrl,
            Set<String> retryStatuses,
            Set<String> targetKeys
    ) {

        RunConfig(
                Path baselinePath,
                Path outputPath,
                Path stopFile,
                int globalConcurrency,
                int perDomainConcurrency,
                long perDomainStartIntervalMillis,
                int maxChannels,
                int itemLimit,
                String proxyHost,
                int proxyPort,
                boolean allowFakeIpNetwork,
                Set<String> retryStatuses,
                Set<String> targetKeys
        ) {
            this(
                    baselinePath,
                    outputPath,
                    stopFile,
                    globalConcurrency,
                    perDomainConcurrency,
                    perDomainStartIntervalMillis,
                    maxChannels,
                    itemLimit,
                    proxyHost,
                    proxyPort,
                    allowFakeIpNetwork,
                    "",
                    retryStatuses,
                    targetKeys
            );
        }

        static RunConfig fromSystemProperties() {
            Path projectRoot = Path.of(System.getProperty("user.dir")).toAbsolutePath().normalize();
            String configuredBaseline = System.getProperty("hotspot.inventoryProbe.baseline", "").strip();
            Path baseline = configuredBaseline.isBlank()
                    ? discoverBaseline(projectRoot)
                    : Path.of(configuredBaseline).toAbsolutePath().normalize();
            Path directory = baseline.getParent();
            String configuredOutput = System.getProperty("hotspot.inventoryProbe.output", "").strip();
            String configuredStopFile = System.getProperty("hotspot.inventoryProbe.stopFile", "").strip();
            return new RunConfig(
                    baseline,
                    configuredOutput.isBlank()
                            ? directory.resolve("live-probe-results.jsonl")
                            : Path.of(configuredOutput).toAbsolutePath().normalize(),
                    configuredStopFile.isBlank()
                            ? directory.resolve("LIVE_PROBE_STOP")
                            : Path.of(configuredStopFile).toAbsolutePath().normalize(),
                    positiveProperty("hotspot.inventoryProbe.globalConcurrency", 16),
                    positiveProperty("hotspot.inventoryProbe.perDomainConcurrency", 2),
                    nonNegativeProperty("hotspot.inventoryProbe.perDomainStartIntervalMillis", 500),
                    nonNegativeProperty("hotspot.inventoryProbe.maxChannels", 0),
                    positiveProperty("hotspot.inventoryProbe.itemLimit", 5),
                    propertyOrEnvironment(
                            "hotspot.inventoryProbe.proxyHost",
                            "HOTSPOT_FETCH_PROXY_HOST",
                            ""
                    ),
                    nonNegativeProperty(
                            "hotspot.inventoryProbe.proxyPort",
                            parseInt(System.getenv("HOTSPOT_FETCH_PROXY_PORT"))
                    ),
                    Boolean.parseBoolean(propertyOrEnvironment(
                            "hotspot.inventoryProbe.allowFakeIpNetwork",
                            "HOTSPOT_FETCH_ALLOW_FAKE_IP_NETWORK",
                            "true"
                    )),
                    propertyOrEnvironment(
                            "hotspot.inventoryProbe.feedProviderBaseUrl",
                            "HOTSPOT_FEED_PROVIDER_BASE_URL",
                            ""
                    ),
                    statusSetProperty("hotspot.inventoryProbe.retryStatuses"),
                    stringSetProperty("hotspot.inventoryProbe.targetKeys")
            );
        }

        RunConfig validated() {
            if (baselinePath == null || !Files.isRegularFile(baselinePath)) {
                throw new IllegalArgumentException("baseline file does not exist: " + baselinePath);
            }
            if (outputPath == null || outputPath.toAbsolutePath().getParent() == null) {
                throw new IllegalArgumentException("output path is invalid");
            }
            if (stopFile == null) {
                throw new IllegalArgumentException("stop file is required");
            }
            if (globalConcurrency <= 0 || perDomainConcurrency <= 0 || itemLimit <= 0) {
                throw new IllegalArgumentException("probe concurrency and item limit must be positive");
            }
            if (perDomainConcurrency > globalConcurrency) {
                throw new IllegalArgumentException("per-domain concurrency cannot exceed global concurrency");
            }
            if (proxyPort < 0 || proxyPort > 65535) {
                throw new IllegalArgumentException("proxy port is invalid");
            }
            if (!feedProviderBaseUrl.isBlank()) {
                URI providerUri;
                try {
                    providerUri = URI.create(feedProviderBaseUrl);
                } catch (IllegalArgumentException ex) {
                    throw new IllegalArgumentException("feed provider base URL is invalid", ex);
                }
                if (!List.of("http", "https").contains(
                        JsonPayloads.valueOrEmpty(providerUri.getScheme()).toLowerCase(Locale.ROOT)
                ) || providerUri.getHost() == null) {
                    throw new IllegalArgumentException("feed provider base URL must be HTTP(S)");
                }
            }
            Set<String> retries = retryStatuses == null ? Set.of() : retryStatuses;
            if (!FINAL_STATUSES.containsAll(retries)) {
                throw new IllegalArgumentException("retry status contains unsupported value: " + retries);
            }
            return this;
        }
    }

    record ProbeTarget(
            String workbookHash,
            String inventoryKey,
            String channelKind,
            String channelName,
            String expectedMode,
            String platformKey,
            String channelKey,
            String sourceUrl,
            String directoryType,
            String fixedRoute,
            String status,
            String registrableDomain
    ) {

        ProbeTarget(
                String workbookHash,
                String inventoryKey,
                String channelKind,
                String channelName,
                String expectedMode,
                String platformKey,
                String channelKey,
                String sourceUrl,
                String status,
                String registrableDomain
        ) {
            this(
                    workbookHash,
                    inventoryKey,
                    channelKind,
                    channelName,
                    expectedMode,
                    platformKey,
                    channelKey,
                    sourceUrl,
                    "",
                    "",
                    status,
                    registrableDomain
            );
        }

        static ProbeTarget from(JsonNode root) {
            String sourceUrl = text(root, "sourceUrl");
            String fixedRoute = fixedProviderRoute(root);
            return new ProbeTarget(
                    text(root, "workbookHash"),
                    text(root, "inventoryKey"),
                    text(root, "channelKind"),
                    text(root, "channelName"),
                    text(root, "expectedMode").toLowerCase(Locale.ROOT),
                    firstNotBlank(text(root, "platformKey"), inventoryKeyPart(text(root, "inventoryKey"), 1)),
                    firstNotBlank(text(root, "channelKey"), inventoryKeyPart(text(root, "inventoryKey"), 2)),
                    sourceUrl,
                    text(root, "directoryType"),
                    fixedRoute,
                    text(root, "status"),
                    resolveRegistrableDomain(firstNotBlank(sourceUrl, fixedRoute))
            );
        }

        boolean executable(String feedProviderBaseUrl) {
            return ("NOT_TESTED".equals(status) || "REQUIRES_CONFIGURATION".equals(status))
                    && rssTarget()
                    && !resolvedFeedUrl(feedProviderBaseUrl).isBlank();
        }

        boolean directRss() {
            return rssTarget()
                    && !sourceUrl.isBlank()
                    && !inventoryKey.isBlank()
                    && !workbookHash.isBlank();
        }

        boolean rssTarget() {
            return "rss".equals(expectedMode)
                    && "rss".equals(channelKind);
        }

        String resolvedFeedUrl(String feedProviderBaseUrl) {
            if (directRss()) {
                return sourceUrl;
            }
            String provider = JsonPayloads.text(feedProviderBaseUrl);
            if (!rssTarget() || provider.isBlank() || fixedRoute.isBlank()) {
                return "";
            }
            return provider.replaceAll("/+$", "") + "/" + fixedRoute.replaceAll("^/+", "");
        }
    }

    record ProbeAttempt(
            int statusCode,
            int itemCount,
            boolean partial,
            boolean notModified,
            String errorCode,
            String message,
            String fieldCoverageJson,
            String adapterVersion,
            String configVersion,
            String resolvedFeedUrl
    ) {

        ProbeAttempt(
                int statusCode,
                int itemCount,
                boolean partial,
                boolean notModified,
                String errorCode,
                String message
        ) {
            this(statusCode, itemCount, partial, notModified, errorCode, message, "{}", "", "", "");
        }
    }

    record ProbeMetadata(
            String actualMode,
            String registrableDomain,
            long channelId,
            String platformKey,
            String channelKey,
            String collectConfigHash,
            String adapterCode
    ) {

        static ProbeMetadata direct(ProbeTarget target) {
            return direct(target, target == null ? "" : target.sourceUrl());
        }

        static ProbeMetadata direct(ProbeTarget target, String resolvedUrl) {
            ProbeTarget safeTarget = target == null
                    ? new ProbeTarget(
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    "invalid-source"
            )
                    : target;
            String safeResolvedUrl = firstNotBlank(resolvedUrl, safeTarget.sourceUrl());
            return new ProbeMetadata(
                    safeTarget.expectedMode(),
                    resolveRegistrableDomain(safeResolvedUrl),
                    0L,
                    safeTarget.platformKey(),
                    safeTarget.channelKey(),
                    digest(safeTarget.expectedMode() + "\n" + safeResolvedUrl),
                    safeTarget.expectedMode()
            );
        }
    }

    record ProbeResult(
            String schemaVersion,
            String workbookHash,
            String inventoryKey,
            String channelKind,
            String actualMode,
            long channelId,
            String platformKey,
            String channelKey,
            String collectConfigHash,
            String adapterCode,
            String registrableDomain,
            String fieldCoverageJson,
            String adapterVersion,
            String configVersion,
            String resolvedFeedUrl,
            String status,
            String reasonCode,
            int statusCode,
            int itemCount,
            long latencyMillis,
            String errorCode,
            String message,
            String validationEnvironment,
            String startedAt,
            String completedAt
    ) {
    }

    record FailureClassification(String status, String reasonCode) {
    }

    record RunSummary(
            int inventoryCount,
            int resumedCount,
            int submittedCount,
            int completedCount,
            int passCount,
            int failureCount,
            boolean stopped
    ) {
    }

    record DatabaseChannelConfig(
            String inventoryKey,
            long channelId,
            String platformKey,
            String channelKey,
            String channelName,
            String collectMode,
            String adapterCode,
            String sourceUrl,
            String homeUrl,
            String configHash,
            String configJson,
            String sourceKind,
            boolean hotlistEnabled,
            boolean subscriptionEnabled,
            String region,
            String language,
            String timezone
    ) {

        static DatabaseChannelConfig from(ResultSet row) throws Exception {
            return new DatabaseChannelConfig(
                    JsonPayloads.text(row.getString("inventory_key")),
                    row.getLong("channel_id"),
                    JsonPayloads.text(row.getString("platform_key")),
                    JsonPayloads.text(row.getString("channel_key")),
                    JsonPayloads.text(row.getString("channel_name")),
                    JsonPayloads.text(row.getString("collect_mode")).toLowerCase(Locale.ROOT),
                    JsonPayloads.text(row.getString("adapter_code")),
                    JsonPayloads.text(row.getString("source_url")),
                    JsonPayloads.text(row.getString("home_url")),
                    JsonPayloads.text(row.getString("config_hash")),
                    JsonPayloads.blankDefault(row.getString("config_json"), "{}"),
                    JsonPayloads.text(row.getString("source_kind")),
                    row.getBoolean("hotlist_enabled"),
                    row.getBoolean("subscription_enabled"),
                    JsonPayloads.text(row.getString("region")),
                    JsonPayloads.text(row.getString("language")),
                    JsonPayloads.text(row.getString("timezone"))
            );
        }

        ProbeMetadata metadata() {
            return metadata(configJson);
        }

        ProbeMetadata metadata(String runtimeConfigJson) {
            return new ProbeMetadata(
                    collectMode,
                    resolveRegistrableDomain(endpointUrl(runtimeConfigJson)),
                    channelId,
                    platformKey,
                    channelKey,
                    configHash,
                    adapterCode
            );
        }

        com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO toFetchChannel(int itemLimit) {
            JsonNode config = JsonPayloads.parseJson(configJson);
            int sourceTopN = Math.max(
                    itemLimit,
                    JsonPayloads.intField(config, "sourceTopN")
            );
            return new com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO(
                    channelKey,
                    channelName,
                    collectMode,
                    homeUrl,
                    configJson,
                    platformKey,
                    firstNotBlank(JsonPayloads.textField(config, "boardKey"), channelKey),
                    HotspotFetchedItem.COLLECTION_MODE_HOT_LIST,
                    JsonPayloads.textField(config, "timeWindow"),
                    region,
                    language,
                    JsonPayloads.textField(config, "mediaType"),
                    sourceTopN,
                    timezone,
                    channelId,
                    sourceKind,
                    hotlistEnabled,
                    subscriptionEnabled,
                    hotlistEnabled ? "hotlist" : ""
            );
        }

        private String endpointUrl() {
            return endpointUrl(configJson);
        }

        private String endpointUrl(String runtimeConfigJson) {
            JsonNode config = JsonPayloads.parseJson(runtimeConfigJson);
            return switch (collectMode) {
                case "rss" -> HotspotConfiguredEndpointResolver.resolveFeedEndpointUrl(config, sourceUrl);
                case "json" -> HotspotConfiguredEndpointResolver.resolveJsonEndpointUrl(config);
                case "html" -> HotspotConfiguredEndpointResolver.resolveHtmlEndpointUrl(config);
                case "adapter" -> HotspotConfiguredEndpointResolver.resolveAnyConfiguredEndpointUrl(config);
                default -> sourceUrl;
            };
        }
    }

    private static String resolveRegistrableDomain(String sourceUrl) {
        try {
            String normalizedUrl = URL_TEMPLATE_PLACEHOLDER.matcher(
                    JsonPayloads.text(sourceUrl)
            ).replaceAll("0");
            String host = URI.create(normalizedUrl).getHost();
            String domain = RegistrableDomainNames.resolve(host);
            return domain.isBlank() ? "invalid-source" : domain;
        } catch (Exception ignored) {
            return "invalid-source";
        }
    }

    private static String inventoryKeyPart(String inventoryKey, int index) {
        String[] parts = JsonPayloads.text(inventoryKey).split(":", 3);
        return index >= 0 && index < parts.length ? parts[index] : "";
    }

    private static String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = JsonPayloads.text(value);
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private static String digest(String value) {
        try {
            return HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256")
                            .digest(JsonPayloads.valueOrEmpty(value).getBytes(StandardCharsets.UTF_8))
            );
        } catch (Exception ex) {
            throw new IllegalStateException("cannot create probe config digest", ex);
        }
    }

    private static final AtomicInteger THREAD_SEQUENCE = new AtomicInteger();
    private static final Set<String> STANDARD_COVERAGE_FIELDS = Set.of(
            "title",
            "url",
            "cover",
            "publishedAt",
            "metric",
            "rank",
            "externalId"
    );

    private static final class DomainGate {

        private final int concurrency;
        private final long startIntervalNanos;
        private final Map<String, Semaphore> semaphores = new ConcurrentHashMap<>();
        private final Map<String, AtomicLong> nextStartNanos = new ConcurrentHashMap<>();

        private DomainGate(int concurrency, long startIntervalMillis) {
            this.concurrency = concurrency;
            this.startIntervalNanos = TimeUnit.MILLISECONDS.toNanos(Math.max(0L, startIntervalMillis));
        }

        Lease acquire(String domain) throws InterruptedException {
            String key = JsonPayloads.blankDefault(domain, "invalid-source");
            Semaphore semaphore = semaphores.computeIfAbsent(key, ignored -> new Semaphore(concurrency, true));
            semaphore.acquire();
            boolean acquired = true;
            try {
                waitForStartSlot(key);
                return semaphore::release;
            } catch (RuntimeException | InterruptedException ex) {
                if (acquired) {
                    semaphore.release();
                }
                throw ex;
            }
        }

        private void waitForStartSlot(String domain) throws InterruptedException {
            if (startIntervalNanos <= 0L) {
                return;
            }
            AtomicLong nextStart = nextStartNanos.computeIfAbsent(domain, ignored -> new AtomicLong());
            long reserved;
            while (true) {
                long now = System.nanoTime();
                long current = nextStart.get();
                reserved = Math.max(now, current);
                if (nextStart.compareAndSet(current, reserved + startIntervalNanos)) {
                    break;
                }
            }
            long waitNanos = reserved - System.nanoTime();
            while (waitNanos > 0L) {
                if (Thread.interrupted()) {
                    throw new InterruptedException("live probe interrupted while waiting for domain rate slot");
                }
                LockSupport.parkNanos(Math.min(waitNanos, TimeUnit.MILLISECONDS.toNanos(100)));
                waitNanos = reserved - System.nanoTime();
            }
        }

        interface Lease extends AutoCloseable {

            @Override
            void close();
        }
    }
}
