package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotChannelBlockedStageEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.external.hotspot.HotspotEndpointUrlRenderer.HotspotRuntimeContext;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Element;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 公开 JSON API 热点 adapter，负责配置化 JSON 来源的独立解析。
 */
class JsonApiHotspotAdapter {

    /**
     * JSON 模板占位符匹配规则。
     */
    private static final Pattern JSON_TEMPLATE_PLACEHOLDER_PATTERN = Pattern.compile("\\{([^{}]+)}");
    /**
     * 财联社公开 Web API 的配置化签名类型。
     */
    private static final String CLS_SIGNATURE_TYPE = "cls";
    /**
     * 51CTO 推荐榜公开接口签名类型。
     */
    private static final String CTO_51_SIGNATURE_TYPE = "51cto";
    /**
     * 酷安公开移动端 API 的运行时签名 Header 策略。
     */
    private static final String COOLAPK_SIGNATURE_TYPE = "coolapk_app_token";
    /**
     * 小红书公开实时热榜的固定客户端请求头策略。
     */
    private static final String XIAOHONGSHU_HOT_LIST_HEADER_STRATEGY = "xiaohongshu_hot_list";
    /**
     * 财联社公开 Web API 固定查询参数。
     */
    private static final Map<String, String> CLS_BASE_QUERY_PARAMS = Map.of(
            "appName", "CailianpressWeb",
            "os", "web",
            "sv", "7.7.5"
    );
    private final BiFunction<String, String, String> bodyLoader;
    private final Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> responseLoader;

    private JsonApiHotspotAdapter(BiFunction<String, String, String> bodyLoader) {
        this.bodyLoader = bodyLoader;
        this.responseLoader = null;
    }

    private JsonApiHotspotAdapter(Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> responseLoader, boolean responseLoaderMarker) {
        this.bodyLoader = null;
        this.responseLoader = responseLoader;
    }

    /**
     * 创建自包含 JSON API adapter，用于配置化 JSON API 解析和测试。
     *
     * @param bodyLoader 响应体加载函数
     * @return JSON API adapter
     */
    public static JsonApiHotspotAdapter withBodyLoader(BiFunction<String, String, String> bodyLoader) {
        return new JsonApiHotspotAdapter(bodyLoader);
    }

    /**
     * 创建自包含 JSON API adapter，用于需要 POST、公开 Header 或请求体的配置化 JSON API。
     *
     * @param requestLoader 响应体加载函数
     * @return JSON API adapter
     */
    public static JsonApiHotspotAdapter withRequestLoader(Function<HotspotConfiguredRequest, String> requestLoader) {
        return new JsonApiHotspotAdapter(request -> new HotspotConfiguredRequest.Response(
                requestLoader == null ? "" : requestLoader.apply(request),
                Map.of()
        ), true);
    }

    /**
     * 创建自包含 JSON API adapter，用于需要读取响应头、preflight 或运行时 Header 的配置化 JSON API。
     *
     * @param responseLoader 响应加载函数
     * @return JSON API adapter
     */
    public static JsonApiHotspotAdapter withResponseLoader(Function<HotspotConfiguredRequest, HotspotConfiguredRequest.Response> responseLoader) {
        return new JsonApiHotspotAdapter(responseLoader, true);
    }

    public HotspotFetchResult fetch(HotspotFetchChannelDTO channel, int limit) {
        HotspotFetchChannelDTO safeChannel = channel == null ? new HotspotFetchChannelDTO("") : channel;
        JsonConfig config = jsonConfig(safeChannel, HotspotRuntimeContext.empty());
        if (config.endpointUrl().isBlank()) {
            return HotspotFetchResult.success(safeChannel, List.of(), HotspotChannelBlockedStageEnum.DISCOVER_URL.getValue(), true);
        }
        AdapterHandoff adapterHandoff = adapterHandoff(config.rawConfig());
        if (adapterHandoff.required()) {
            return new HotspotFetchResult(
                    safeChannel.sourceKey(),
                    config.sourceName(),
                    Instant.now().toString(),
                    List.of(),
                    true,
                    false,
                    adapterHandoff.blockedStage(),
                    "",
                    adapterHandoff.message(),
                    "",
                    adapterHandoff.diagnosticJson()
            );
        }
        HotspotChannelConfigSecurityPolicy.assertSafeJsonApiRuntimeConfig(config.rawConfig());
        int safeLimit = Math.max(0, limit);
        HotspotRuntimeContext runtimeContext = httpSequenceRuntimeContext(config);
        PaginationConfig pagination = paginationConfig(config.rawConfig());
        FetchPayload payload = fetchPayloads(safeChannel, runtimeContext, pagination, safeLimit);
        List<HotspotFetchedItem> items = payload.items();
        return new HotspotFetchResult(
                safeChannel.sourceKey(),
                config.sourceName(),
                Instant.now().toString(),
                items,
                items.isEmpty(),
                false,
                items.isEmpty() ? HotspotChannelBlockedStageEnum.PARSE.getValue() : "",
                "",
                "",
                payload.payloadDigest(),
                payload.diagnosticJson()
        );
    }

    private JsonConfig jsonConfig(HotspotFetchChannelDTO channel, HotspotRuntimeContext runtimeContext) {
        JsonNode config = JsonPayloads.parseJson(channel.rawConfigJson());
        long nowMillis = Instant.now().toEpochMilli();
        String endpointUrl = renderEndpointUrl(
                HotspotConfiguredEndpointResolver.resolveJsonEndpointUrl(config),
                config,
                nowMillis,
                runtimeContext
        );
        HotspotSourceConfigContext sourceContext = HotspotSourceConfigContext.from(channel, config, endpointUrl);
        return new JsonConfig(
                config,
                endpointUrl,
                sourceContext.sourceName(),
                sourceContext.referer(),
                sourceContext,
                HotspotEndpointUrlRenderer.renderTimePlaceholders(JsonPayloads.textField(config, "itemsPath"), nowMillis),
                firstNotBlank(JsonPayloads.textField(config, "externalIdPath"), JsonPayloads.textField(config, "external_id_path")),
                firstNotBlank(JsonPayloads.textField(config, "rankPath"), JsonPayloads.textField(config, "rank_path")),
                JsonPayloads.textField(config, "titlePath"),
                JsonPayloads.textField(config, "urlPath"),
                firstNotBlank(JsonPayloads.textField(config, "urlTemplate"), JsonPayloads.textField(config, "url_template")),
                firstNotBlank(JsonPayloads.textField(config, "mobileUrlPath"), JsonPayloads.textField(config, "mobile_url_path")),
                JsonPayloads.textField(config, "summaryPath"),
                firstNotBlank(JsonPayloads.textField(config, "contentPath"), JsonPayloads.textField(config, "content_path")),
                textArrayField(config, "contentJoinPaths", "content_join_paths"),
                firstNotBlank(JsonPayloads.textField(config, "contentFormat"), JsonPayloads.textField(config, "content_format")),
                firstNotBlank(JsonPayloads.textField(config, "contentTemplate"), JsonPayloads.textField(config, "content_template")),
                config.path("contentAllowsTitleEquivalent").asBoolean(
                        config.path("content_allows_title_equivalent").asBoolean(false)
                ),
                firstNotBlank(JsonPayloads.textField(config, "sourceUpdatedAtPath"), JsonPayloads.textField(config, "source_updated_at_path")),
                firstNotBlank(JsonPayloads.textField(config, "sourceLifecyclePath"), JsonPayloads.textField(config, "source_lifecycle_path")),
                firstNotBlank(JsonPayloads.textField(config, "deletedPath"), JsonPayloads.textField(config, "deleted_path")),
                firstNotBlank(JsonPayloads.textField(config, "retractedPath"), JsonPayloads.textField(config, "retracted_path")),
                textArrayField(config, "deletedValues", "deleted_values"),
                textArrayField(config, "retractedValues", "retracted_values"),
                JsonPayloads.textField(config, "imagePath"),
                firstNotBlank(JsonPayloads.textField(config, "imageUrlTemplate"), JsonPayloads.textField(config, "image_url_template")),
                firstNotBlank(JsonPayloads.textField(config, "authorPath"), JsonPayloads.textField(config, "author_path")),
                JsonPayloads.textField(config, "hotPath"),
                firstNotBlank(JsonPayloads.textField(config, "rawHeatTextPath"), JsonPayloads.textField(config, "raw_heat_text_path")),
                HotspotConfiguredPayloadReader.stringMapField(config, "metricPaths", "metric_paths"),
                JsonPayloads.textField(config, "publishedAtPath"),
                JsonPayloads.textField(config, "bodyPrefixRegex"),
                JsonPayloads.textField(config, "bodySuffixRegex"),
                firstNotBlank(
                        JsonPayloads.textField(config, "jsonScriptSelector"),
                        JsonPayloads.textField(config, "json_script_selector")
                ),
                HotspotConfiguredRequest.fromJsonConfig(
                        config,
                        endpointUrl,
                        sourceContext.referer(),
                        HotspotConfiguredPayloadReader.renderedStringMapField(config, nowMillis, runtimeContext, "headers"),
                        nowMillis,
                        runtimeContext
                ).withRuntimeHeaders(signatureRuntimeHeaders(config, nowMillis)),
                firstNotBlank(JsonPayloads.textField(config, "itemsPathValuePath"), JsonPayloads.textField(config, "items_path_value_path")),
                firstNotBlank(JsonPayloads.textField(config, "itemsPathTemplate"), JsonPayloads.textField(config, "items_path_template")),
                firstNotBlank(JsonPayloads.textField(config, "itemRefPath"), JsonPayloads.textField(config, "item_ref_path")),
                firstNotBlank(JsonPayloads.textField(config, "itemPathTemplate"), JsonPayloads.textField(config, "item_path_template")),
                JsonPayloads.textField(config, "titleRegex"),
                JsonPayloads.textField(config, "summaryRegex"),
                JsonPayloads.textField(config, "excludePath"),
                JsonPayloads.textField(config, "excludeContains"),
                configuredExcludeRules(config),
                firstExistingObject(config, "itemDetailRequest", "item_detail_request", "detailRequest", "detail_request")
        );
    }

    private String renderEndpointUrl(String endpointUrl, JsonNode config, long nowMillis, HotspotRuntimeContext runtimeContext) {
        String renderedUrl = HotspotEndpointUrlRenderer.renderRuntimeText(endpointUrl, nowMillis, runtimeContext).strip();
        Map<String, String> params = HotspotEndpointUrlRenderer.queryParams(config, nowMillis, runtimeContext);
        if (renderedUrl.isBlank()) {
            return renderedUrl;
        }
        String signatureType = firstNotBlank(
                JsonPayloads.textField(config, "signatureType"),
                JsonPayloads.textField(config, "signType"),
                JsonPayloads.textField(config, "signature_type"),
                JsonPayloads.textField(config, "sign_type")
        );
        if (CLS_SIGNATURE_TYPE.equalsIgnoreCase(signatureType)) {
            return renderClsSignedUrl(renderedUrl, params);
        }
        if (CTO_51_SIGNATURE_TYPE.equalsIgnoreCase(signatureType)
                || "51cto_recommend".equalsIgnoreCase(signatureType)) {
            return render51CtoSignedUrl(renderedUrl, params, config, runtimeContext);
        }
        return HotspotEndpointUrlRenderer.appendQueryParams(renderedUrl, params);
    }

    private String render51CtoSignedUrl(
            String endpointUrl,
            Map<String, String> params,
            JsonNode config,
            HotspotRuntimeContext runtimeContext
    ) {
        LinkedHashMap<String, String> signedParams = new LinkedHashMap<>(params == null ? Map.of() : params);
        String captureName = firstNotBlank(
                JsonPayloads.textField(config, "signatureCaptureName"),
                JsonPayloads.textField(config, "signature_capture_name")
        );
        String token = runtimeContext == null || captureName.isBlank()
                ? ""
                : JsonPayloads.valueOrEmpty(runtimeContext.resolve("capture", captureName)).strip();
        String timestamp = JsonPayloads.valueOrEmpty(signedParams.get("timestamp")).strip();
        if (token.isBlank() || timestamp.isBlank()) {
            return HotspotEndpointUrlRenderer.appendQueryParams(endpointUrl, signedParams);
        }
        signedParams.put("token", token);
        String signaturePath = JsonPayloads.blankDefault(
                JsonPayloads.textField(config, "signaturePath"),
                "index/index/recommend"
        );
        String sortedParameterNames = signedParams.keySet().stream()
                .filter(name -> !"sign".equalsIgnoreCase(name))
                .sorted()
                .collect(java.util.stream.Collectors.joining(","));
        String inner = HotspotPayloadDigest.hexDigest(
                "MD5",
                sortedParameterNames
                        + HotspotPayloadDigest.hexDigest("MD5", token)
                        + timestamp
        );
        signedParams.put(
                "sign",
                HotspotPayloadDigest.hexDigest(
                        "MD5",
                        HotspotPayloadDigest.hexDigest("MD5", signaturePath) + inner
                )
        );
        return HotspotEndpointUrlRenderer.appendQueryParams(endpointUrl, signedParams);
    }

    private FetchPayload fetchPayloads(
            HotspotFetchChannelDTO channel,
            HotspotRuntimeContext runtimeContext,
            PaginationConfig pagination,
            int limit
    ) {
        ArrayList<HotspotFetchedItem> items = new ArrayList<>();
        StringBuilder digestSource = new StringBuilder();
        int maxPages = pagination.maxPages();
        int startPage = pagination.startPage();
        String cursor = pagination.startCursor();
        int requestCount = 0;
        int pageCount = 0;
        String emptyReason = "";
        for (int offset = 0; offset < maxPages && (limit <= 0 || items.size() < limit); offset++) {
            HotspotRuntimeContext pageContext = paginationContext(runtimeContext, pagination, startPage + offset, cursor);
            JsonConfig pageConfig = jsonConfig(channel, pageContext);
            HotspotConfiguredRequest request = withDerivedRuntimeHeaders(pageConfig, pageContext);
            String body = JsonPayloads.valueOrEmpty(loadResponse(request).body()).strip();
            requestCount++;
            if (body.isBlank()) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED);
            }
            JsonNode root = JsonPayloads.parseJson(cleanJsonBody(body, pageConfig));
            if (root == null || root.isMissingNode() || root.isNull()) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_PARSE_FAILED);
            }
            digestSource.append(root);
            int remainingLimit = limit <= 0 ? 0 : limit - items.size();
            List<HotspotFetchedItem> pageItems = parseItems(root, pageConfig, remainingLimit);
            pageCount++;
            if (pageItems.isEmpty() && pagination.stopWhenEmpty()) {
                emptyReason = "empty_page";
                break;
            }
            items.addAll(pageItems);
            if (!shouldContinuePagination(root, pagination)) {
                break;
            }
            String nextCursor = nextCursor(root, pagination);
            if (pagination.cursorEnabled()) {
                if (nextCursor.isBlank()) {
                    break;
                }
                cursor = nextCursor;
            }
        }
        return new FetchPayload(
                items,
                HotspotPayloadDigest.shortSha256(digestSource.toString()),
                diagnosticJson(pagination.enabled(), requestCount, pageCount, items.size(), emptyReason)
        );
    }

    private HotspotRuntimeContext paginationContext(
            HotspotRuntimeContext runtimeContext,
            PaginationConfig pagination,
            int page,
            String cursor
    ) {
        HotspotRuntimeContext context = pagination.enabled()
                ? runtimeContext.withVariable("page", String.valueOf(page))
                : runtimeContext;
        if (pagination.cursorEnabled() && !JsonPayloads.valueOrEmpty(cursor).strip().isBlank()) {
            context = context.withVariable(pagination.cursorVariable(), cursor);
        }
        return context;
    }

    private HotspotConfiguredRequest withDerivedRuntimeHeaders(JsonConfig config, HotspotRuntimeContext runtimeContext) {
        LinkedHashMap<String, String> headers = new LinkedHashMap<>();
        headers.putAll(preflightRuntimeHeaders(config));
        if (runtimeContext != null) {
            headers.putAll(runtimeContext.runtimeHeaders());
        }
        return config.request().withRuntimeHeaders(headers);
    }

    private AdapterHandoff adapterHandoff(JsonNode config) {
        boolean requiresLogin = boolField(config, "requiresLogin", "requires_login", "requiresAuth", "requires_auth");
        boolean requiresCookie = boolField(config, "requiresCookie", "requires_cookie");
        boolean requiresSignature = boolField(config, "requiresSignature", "requires_signature");
        boolean requiresBrowser = boolField(config, "requiresBrowser", "requires_browser", "browserRequired", "browser_required");
        boolean requiresProxy = boolField(config, "requiresProxy", "requires_proxy");
        boolean requiresCaptcha = boolField(config, "requiresCaptcha", "requires_captcha", "captchaRequired", "captcha_required");
        boolean required = requiresLogin || requiresCookie || requiresSignature || requiresBrowser || requiresProxy || requiresCaptcha;
        if (!required) {
            return AdapterHandoff.none();
        }
        String blockedStage;
        if (requiresLogin || requiresCookie) {
            blockedStage = HotspotChannelBlockedStageEnum.AUTH.getValue();
        } else if (requiresSignature) {
            blockedStage = HotspotChannelBlockedStageEnum.SIGNATURE.getValue();
        } else if (requiresCaptcha) {
            blockedStage = HotspotChannelBlockedStageEnum.CAPTCHA.getValue();
        } else {
            blockedStage = HotspotChannelBlockedStageEnum.STABILITY.getValue();
        }
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("requiresAdapter", true);
        diagnostic.put("requiresLogin", requiresLogin);
        diagnostic.put("requiresCookie", requiresCookie);
        diagnostic.put("requiresSignature", requiresSignature);
        diagnostic.put("requiresBrowser", requiresBrowser);
        diagnostic.put("requiresProxy", requiresProxy);
        diagnostic.put("requiresCaptcha", requiresCaptcha);
        return new AdapterHandoff(true, blockedStage, "热点渠道需要受限 adapter 执行", JsonPayloads.toJsonString(diagnostic));
    }

    private HotspotRuntimeContext httpSequenceRuntimeContext(JsonConfig config) {
        HotspotRuntimeContext context = HotspotRuntimeContext.empty();
        JsonNode steps = HotspotConfiguredPayloadReader.firstExistingField(config.rawConfig(), "httpSequence", "http_sequence");
        if (steps == null || !steps.isArray()) {
            return context;
        }
        long nowMillis = Instant.now().toEpochMilli();
        for (JsonNode step : steps) {
            if (step == null || !step.isObject()) {
                continue;
            }
            HotspotConfiguredRequest request = sequenceRequest(step, config.referer(), nowMillis, context);
            if (request.url().isBlank()) {
                continue;
            }
            HotspotConfiguredRequest.Response response = loadResponse(request.withRuntimeHeaders(context.runtimeHeaders()));
            captureSequenceCookies(step, response, context);
            captureSequenceValues(step, response, context);
        }
        return context;
    }

    private HotspotConfiguredRequest sequenceRequest(
            JsonNode step,
            String fallbackReferer,
            long nowMillis,
            HotspotRuntimeContext context
    ) {
        String endpointUrl = HotspotEndpointUrlRenderer.renderEndpointUrl(
                HotspotConfiguredEndpointResolver.resolveAnyConfiguredEndpointUrl(step),
                step,
                nowMillis,
                context
        );
        String referer = HotspotEndpointUrlRenderer.renderRuntimeText(
                firstNotBlank(JsonPayloads.textField(step, "referer"), fallbackReferer),
                nowMillis,
                context
        );
        Map<String, String> headers = HotspotConfiguredPayloadReader.renderedStringMapField(
                step,
                nowMillis,
                context,
                "headers"
        );
        return HotspotConfiguredRequest.fromJsonConfig(step, endpointUrl, referer, headers, nowMillis, context);
    }

    private void captureSequenceCookies(JsonNode step, HotspotConfiguredRequest.Response response, HotspotRuntimeContext context) {
        if (!(step.path("captureCookies").asBoolean(false) || step.path("capture_cookies").asBoolean(false))) {
            return;
        }
        List<String> allowedNames = textArrayField(step, "cookieNames", "cookie_names");
        for (String header : response.headerValues("Set-Cookie")) {
            int pairEnd = header.indexOf(';');
            String pair = pairEnd < 0 ? header : header.substring(0, pairEnd);
            int separator = pair.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            String name = pair.substring(0, separator).strip();
            String value = pair.substring(separator + 1).strip();
            if (!name.isBlank() && !value.isBlank() && (allowedNames.isEmpty() || allowedNames.contains(name))) {
                context.putCookie(name, value);
            }
        }
    }

    private void captureSequenceValues(JsonNode step, HotspotConfiguredRequest.Response response, HotspotRuntimeContext context) {
        JsonNode captures = HotspotConfiguredPayloadReader.firstObjectField(step, "captures", "capture");
        if (captures == null) {
            return;
        }
        captures.fields().forEachRemaining(entry -> {
            String name = JsonPayloads.valueOrEmpty(entry.getKey()).strip();
            String value = capturedSequenceValue(entry.getValue(), response);
            if (!name.isBlank() && !value.isBlank()) {
                context.putCapture(name, value);
            }
        });
    }

    private String capturedSequenceValue(JsonNode spec, HotspotConfiguredRequest.Response response) {
        if (spec == null || spec.isMissingNode() || spec.isNull()) {
            return "";
        }
        if (spec.isTextual()) {
            return applyFirstGroupRegex(response.body(), spec.asText(""));
        }
        String from = firstNotBlank(JsonPayloads.textField(spec, "from"), JsonPayloads.textField(spec, "type"));
        String value;
        if ("header".equalsIgnoreCase(from) || !JsonPayloads.textField(spec, "header").isBlank()) {
            value = firstSequenceHeader(response, firstNotBlank(JsonPayloads.textField(spec, "header"), JsonPayloads.textField(spec, "path")));
        } else if ("jsonPath".equalsIgnoreCase(from) || "json_path".equalsIgnoreCase(from) || !JsonPayloads.textField(spec, "path").isBlank()) {
            value = sequenceJsonPathValue(response.body(), JsonPayloads.textField(spec, "path"));
        } else {
            value = response.body();
        }
        String regex = JsonPayloads.textField(spec, "regex");
        return regex.isBlank() ? JsonPayloads.valueOrEmpty(value).strip() : applyFirstGroupRegex(value, regex);
    }

    private String firstSequenceHeader(HotspotConfiguredRequest.Response response, String headerName) {
        List<String> values = response.headerValues(headerName);
        return values.isEmpty() ? "" : JsonPayloads.valueOrEmpty(values.getFirst()).strip();
    }

    private String sequenceJsonPathValue(String body, String path) {
        JsonNode root = JsonPayloads.parseJson(body);
        return HotspotJsonPathReader.firstScalarText(HotspotJsonPathReader.selectPath(root, path));
    }

    private PaginationConfig paginationConfig(JsonNode rawConfig) {
        JsonNode pagination = HotspotConfiguredPayloadReader.firstObjectField(rawConfig, "pagination");
        if (pagination == null) {
            return PaginationConfig.disabled();
        }
        int maxPages = boundedInt(pagination, 1, Integer.MAX_VALUE, "maxPages", "max_pages", "pages");
        int startPage = boundedInt(pagination, 1, Integer.MAX_VALUE, "startPage", "start_page", "start", "from");
        String cursorVariable = firstNotBlank(
                JsonPayloads.textField(pagination, "cursorVariable"),
                JsonPayloads.textField(pagination, "cursor_variable"),
                "cursor"
        );
        String startCursor = firstNotBlank(
                JsonPayloads.textField(pagination, "startCursor"),
                JsonPayloads.textField(pagination, "start_cursor")
        );
        String nextCursorPath = firstNotBlank(
                JsonPayloads.textField(pagination, "nextCursorPath"),
                JsonPayloads.textField(pagination, "next_cursor_path"),
                JsonPayloads.textField(pagination, "cursorPath"),
                JsonPayloads.textField(pagination, "cursor_path")
        );
        String hasMorePath = firstNotBlank(
                JsonPayloads.textField(pagination, "hasMorePath"),
                JsonPayloads.textField(pagination, "has_more_path")
        );
        boolean stopWhenEmpty = pagination.path("stopWhenEmpty").asBoolean(pagination.path("stop_when_empty").asBoolean(false));
        boolean cursorEnabled = !nextCursorPath.isBlank() || !startCursor.isBlank();
        boolean enabled = maxPages > 1 || cursorEnabled;
        return enabled
                ? new PaginationConfig(true, startPage, maxPages, cursorVariable, startCursor, nextCursorPath, hasMorePath, stopWhenEmpty)
                : PaginationConfig.disabled();
    }

    private boolean shouldContinuePagination(JsonNode root, PaginationConfig pagination) {
        if (!pagination.enabled()) {
            return false;
        }
        if (pagination.hasMorePath().isBlank()) {
            return true;
        }
        JsonNode node = HotspotJsonPathReader.selectPath(root, pagination.hasMorePath());
        if (node == null || node.isMissingNode() || node.isNull()) {
            return true;
        }
        if (node.isBoolean()) {
            return node.asBoolean();
        }
        if (node.isNumber()) {
            return node.asInt() != 0;
        }
        String text = JsonPayloads.nodeText(node).strip().toLowerCase(Locale.ROOT);
        return !("false".equals(text) || "0".equals(text) || "no".equals(text) || "n".equals(text));
    }

    private String nextCursor(JsonNode root, PaginationConfig pagination) {
        if (!pagination.cursorEnabled() || pagination.nextCursorPath().isBlank()) {
            return "";
        }
        return HotspotJsonPathReader.firstScalarText(HotspotJsonPathReader.selectPath(root, pagination.nextCursorPath()));
    }

    private int boundedInt(JsonNode config, int fallback, int max, String... fields) {
        int value = fallback;
        for (String field : fields) {
            JsonNode node = config == null ? null : config.get(field);
            if (node == null || node.isMissingNode() || node.isNull()) {
                continue;
            }
            if (node.isNumber()) {
                value = node.asInt(fallback);
                break;
            }
            try {
                value = Integer.parseInt(JsonPayloads.nodeText(node));
                break;
            } catch (NumberFormatException ignored) {
                value = fallback;
            }
        }
        if (value < 1) {
            return fallback;
        }
        return Math.min(value, max);
    }

    private boolean boolField(JsonNode config, String... fields) {
        if (fields == null) {
            return false;
        }
        for (String field : fields) {
            JsonNode node = config == null ? null : config.get(field);
            if (node == null || node.isMissingNode() || node.isNull()) {
                continue;
            }
            if (node.isBoolean()) {
                return node.asBoolean();
            }
            String text = JsonPayloads.nodeText(node).strip().toLowerCase(Locale.ROOT);
            if ("true".equals(text) || "1".equals(text) || "yes".equals(text) || "y".equals(text)) {
                return true;
            }
            if ("false".equals(text) || "0".equals(text) || "no".equals(text) || "n".equals(text)) {
                return false;
            }
        }
        return false;
    }

    private String diagnosticJson(boolean usedPagination, int requestCount, int pageCount, int parsedItemCount, String emptyReason) {
        ObjectNode diagnostic = JsonPayloads.objectNode();
        diagnostic.put("usedPagination", usedPagination);
        diagnostic.put("requestCount", Math.max(requestCount, 0));
        diagnostic.put("pageCount", Math.max(pageCount, 0));
        diagnostic.put("parsedItemCount", Math.max(parsedItemCount, 0));
        diagnostic.put("emptyReason", JsonPayloads.valueOrEmpty(emptyReason).strip());
        return JsonPayloads.toJsonString(diagnostic);
    }

    private List<ConfiguredExcludeRule> configuredExcludeRules(JsonNode config) {
        JsonNode rules = config == null ? null : config.get("excludeRules");
        if (rules == null || !rules.isArray()) {
            return List.of();
        }
        ArrayList<ConfiguredExcludeRule> result = new ArrayList<>();
        for (JsonNode rule : rules) {
            String path = JsonPayloads.textField(rule, "path");
            String equals = JsonPayloads.textField(rule, "equals");
            String contains = JsonPayloads.textField(rule, "contains");
            if (!path.isBlank() && (!equals.isBlank() || !contains.isBlank())) {
                result.add(new ConfiguredExcludeRule(path, equals, contains));
            }
        }
        return result;
    }

    private List<HotspotFetchedItem> parseItems(JsonNode root, JsonConfig config, int limit) {
        JsonNode items = configuredItemsNode(root, config);
        List<ConfiguredJsonItem> itemNodes = configuredJsonItems(root, items, config);
        Set<String> sharedDecorativeCoverUrls = HotspotImageCandidateExtractor.sharedDecorativeCoverUrls(
                itemNodes.stream()
                        .map(configuredItem -> imageUrl(configuredItem.node(), config))
                        .toList()
        );
        int detailRequestCount = 0;
        int detailRequestLimit = itemDetailRequestLimit(config.itemDetailRequest(), itemNodes.size());
        ArrayList<HotspotFetchedItem> result = new ArrayList<>();
        for (int index = 0; index < itemNodes.size() && (limit <= 0 || result.size() < limit); index++) {
            ConfiguredJsonItem configuredItem = itemNodes.get(index);
            JsonNode item = configuredItem.node();
            if (shouldExcludeJsonItem(item, config)) {
                continue;
            }
            String sourceLifecycle = sourceLifecycle(item, config);
            String title = HotspotTextSanitizer.cleanHtmlText(applyFirstGroupRegex(configuredJsonText(item, config.titlePath(), "title", "headline", "name"), config.titleRegex()));
            if (title.isBlank() && HotspotFetchedItem.SOURCE_LIFECYCLE_ACTIVE.equals(sourceLifecycle)) {
                continue;
            }
            String rawContent = joinedConfiguredJsonText(item, config.contentJoinPaths());
            if (rawContent.isBlank()) {
                rawContent = configuredJsonText(item, config.contentPath());
            }
            ItemDetailContent detailContent = ItemDetailContent.empty();
            if (rawContent.isBlank() && detailRequestCount < detailRequestLimit) {
                detailRequestCount++;
                detailContent = loadItemDetailContent(item, config);
                rawContent = detailContent.content();
            }
            String summary = HotspotTextSanitizer.cleanHtmlText(applyFirstGroupRegex(firstNotBlank(
                    configuredJsonText(item, config.summaryPath(), "summary", "description", "desc"),
                    detailContent.summary()
            ), config.summaryRegex()));
            double rawHeatValue = firstJsonNumber(item, config.hotPath(), "hot", "score", "heat", "views");
            int rankNo = HotspotFetchedItem.SOURCE_LIFECYCLE_ACTIVE.equals(sourceLifecycle)
                    ? rankNo(item, config, result.size() + 1)
                    : 0;
            int rankWindow = limit > 0
                    ? Math.max(limit - result.size(), 1)
                    : Math.max(itemNodes.size(), 1);
            HeatSignal heatSignal = heatSignal(rawHeatValue, rankNo, rankWindow * 5D);
            String url = itemUrl(item, config);
            String imageUrl = firstNotBlank(imageUrl(item, config), detailContent.imageUrl());
            boolean sharedDecorativeCover = sharedDecorativeCoverUrls.contains(imageUrl);
            if (sharedDecorativeCover) {
                imageUrl = "";
            }
            HotspotImageCandidateExtractor.CoverEvidence coverEvidence = sharedDecorativeCover
                    ? HotspotImageCandidateExtractor.suppressedCoverEvidence("shared_decorative_cover")
                    : HotspotImageCandidateExtractor.coverEvidence(imageUrl, "platform_cover");
            String rawPublishedAt = configuredJsonText(item, config.publishedAtPath(), "publishedAt", "published_at", "published", "createdAt", "created_at", "date");
            String fetchedAt = Instant.now().toString();
            HotspotPublishedAtParser.PublishedAtEvidence publishedAtEvidence = HotspotPublishedAtParser.parsePublishedAtEvidence(
                    rawPublishedAt,
                    config.sourceContext().sourceTimezone(),
                    fetchedAt
            );
            String externalId = firstNotBlank(configuredJsonText(item, config.externalIdPath(), "id", "objectID", "object_id", "itemId", "item_id", "guid", "uuid", "bvid"), configuredItem.objectKey());
            if (!HotspotFetchedItem.SOURCE_LIFECYCLE_ACTIVE.equals(sourceLifecycle)
                    && externalId.isBlank()
                    && url.isBlank()) {
                continue;
            }
            String rawHeatText = configuredJsonText(item, config.rawHeatTextPath(), config.hotPath(), "hot", "score", "heat", "views");
            String metricJson = metricJson(item, config);
            String author = HotspotTextSanitizer.cleanHtmlText(firstNotBlank(
                    configuredJsonText(
                            item,
                            config.authorPath(),
                            "author.name",
                            "author",
                            "user.name",
                            "user.nickname",
                            "nickname",
                            "source"
                    ),
                    detailContent.author()
            ));
            if (rawContent.isBlank()) {
                rawContent = renderJsonTemplate(item, config.contentTemplate());
            }
            HotspotTextSanitizer.SanitizedContent content = HotspotTextSanitizer.sanitizeConfiguredBody(
                    rawContent,
                    firstNotBlank(detailContent.contentFormat(), config.contentFormat()),
                    firstNotBlank(url, config.referer(), config.endpointUrl()),
                    title,
                    summary,
                    author,
                    coverEvidence.coverUrl(),
                    config.contentAllowsTitleEquivalent()
            );
            String sourceUpdatedAt = HotspotPublishedAtParser.parsePublishedAt(configuredJsonText(
                    item,
                    config.sourceUpdatedAtPath(),
                    "updatedAt",
                    "updated_at",
                    "date_modified"
            ));
            if (sourceUpdatedAt.isBlank()) {
                sourceUpdatedAt = HotspotPublishedAtParser.parsePublishedAt(detailContent.sourceUpdatedAt());
            }
            result.add(new HotspotFetchedItem(
                    title,
                    config.sourceName(),
                    url,
                    url,
                    "",
                    url,
                    coverEvidence.coverUrl(),
                    coverEvidence.coverSource(),
                    coverEvidence.coverConfidence(),
                    coverEvidence.coverFallbackReason(),
                    heatSignal.hot(),
                    heatSignal.rawHeatValue(),
                    heatSignal.type(),
                    heatSignal.confidence(),
                    firstNotBlank(summary, title),
                    publishedAtEvidence.publishedAt(),
                    rawPublishedAt,
                    rawPublishedAt.isBlank() ? "" : "json:publishedAtPath",
                    publishedAtEvidence.precision(),
                    publishedAtEvidence.confidence(),
                    externalId,
                    rankNo,
                    rankNo > 0 ? 1D : 0D,
                    rawHeatText,
                    metricType(rawHeatText, metricJson, rawHeatValue),
                    "",
                    metricConfidence(rawHeatValue, metricJson),
                    metricJson,
                    author,
                    HotspotUrlNormalizer.normalize(
                            configuredJsonText(item, config.mobileUrlPath(), "mobileUrl", "mobile_url", "mUrl", "m_url"),
                            config.referer(),
                            config.endpointUrl()
                    ),
                    extractPathJson(config),
                    fieldCoverageJson(title, url, imageUrl, publishedAtEvidence.publishedAt(), rawHeatValue, rankNo, externalId),
                    HotspotPayloadDigest.shortSha256(item.toString()),
                    HotspotFetchedItem.CONTENT_FORMAT_NONE,
                    "",
                    ""
            ).withContent(content.format(), content.body(), sourceUpdatedAt)
                    .withSourceLifecycle(sourceLifecycle));
        }
        return result;
    }

    private String sourceLifecycle(JsonNode item, JsonConfig config) {
        if (configuredBoolean(item, config.retractedPath())) {
            return HotspotFetchedItem.SOURCE_LIFECYCLE_RETRACTED;
        }
        if (configuredBoolean(item, config.deletedPath())) {
            return HotspotFetchedItem.SOURCE_LIFECYCLE_DELETED;
        }
        String value = configuredJsonText(item, config.sourceLifecyclePath()).strip().toLowerCase(Locale.ROOT);
        if (matchesLifecycleValue(value, config.retractedValues(), List.of("retracted", "withdrawn"))) {
            return HotspotFetchedItem.SOURCE_LIFECYCLE_RETRACTED;
        }
        if (matchesLifecycleValue(value, config.deletedValues(), List.of("deleted", "removed", "gone"))) {
            return HotspotFetchedItem.SOURCE_LIFECYCLE_DELETED;
        }
        return HotspotFetchedItem.SOURCE_LIFECYCLE_ACTIVE;
    }

    private boolean configuredBoolean(JsonNode item, String path) {
        JsonNode value = HotspotJsonPathReader.firstNode(item, path);
        if (value == null || value.isMissingNode() || value.isNull()) {
            return false;
        }
        if (value.isBoolean()) {
            return value.asBoolean();
        }
        String text = HotspotJsonPathReader.firstScalarText(value).strip().toLowerCase(Locale.ROOT);
        return "true".equals(text) || "1".equals(text) || "yes".equals(text);
    }

    private boolean matchesLifecycleValue(String value, List<String> configured, List<String> defaults) {
        if (value == null || value.isBlank()) {
            return false;
        }
        List<String> candidates = configured == null || configured.isEmpty() ? defaults : configured;
        return candidates.stream()
                .map(candidate -> JsonPayloads.valueOrEmpty(candidate).strip().toLowerCase(Locale.ROOT))
                .anyMatch(value::equals);
    }

    private String extractPathJson(JsonConfig config) {
        var evidence = JsonPayloads.objectNode();
        evidence.put("items", JsonPayloads.valueOrEmpty(config.itemsPath()));
        evidence.put("externalId", JsonPayloads.valueOrEmpty(config.externalIdPath()));
        evidence.put("rank", JsonPayloads.valueOrEmpty(config.rankPath()));
        evidence.put("title", JsonPayloads.valueOrEmpty(config.titlePath()));
        evidence.put("url", JsonPayloads.valueOrEmpty(config.urlPath()));
        evidence.put("cover", JsonPayloads.valueOrEmpty(config.imagePath()));
        evidence.put("hot", JsonPayloads.valueOrEmpty(config.hotPath()));
        evidence.put("publishedAt", JsonPayloads.valueOrEmpty(config.publishedAtPath()));
        return JsonPayloads.toJsonString(evidence);
    }

    private String fieldCoverageJson(String title, String url, String imageUrl, String publishedAt, double rawHeatValue, int rankNo, String externalId) {
        var coverage = JsonPayloads.objectNode();
        coverage.put("title", !JsonPayloads.valueOrEmpty(title).isBlank());
        coverage.put("url", !JsonPayloads.valueOrEmpty(url).isBlank());
        coverage.put("cover", !JsonPayloads.valueOrEmpty(imageUrl).isBlank());
        coverage.put("publishedAt", !JsonPayloads.valueOrEmpty(publishedAt).isBlank());
        coverage.put("metric", rawHeatValue > 0D);
        coverage.put("rank", rankNo > 0);
        coverage.put("externalId", !JsonPayloads.valueOrEmpty(externalId).isBlank());
        return JsonPayloads.toJsonString(coverage);
    }

    private String metricType(String rawHeatText, String metricJson, double rawHeatValue) {
        if (rawHeatValue > 0D || !JsonPayloads.valueOrEmpty(rawHeatText).isBlank() || hasMetricJson(metricJson)) {
            return "unknownMetric";
        }
        return HotspotFetchedItem.METRIC_TYPE_UNKNOWN;
    }

    private double metricConfidence(double rawHeatValue, String metricJson) {
        return rawHeatValue > 0D || hasMetricJson(metricJson) ? 1D : 0D;
    }

    private boolean hasMetricJson(String metricJson) {
        String text = JsonPayloads.valueOrEmpty(metricJson).strip();
        return !text.isBlank() && !"{}".equals(text);
    }

    private HeatSignal heatSignal(double rawHeatValue, int rankNo, double rankFallbackHot) {
        if (rawHeatValue > 0D) {
            return new HeatSignal(rawHeatValue, rawHeatValue, HotspotFetchedItem.HEAT_SIGNAL_REAL_METRIC, 1.0D);
        }
        if (rankNo > 0) {
            return new HeatSignal(Math.max(rankFallbackHot, 1D), 0D, HotspotFetchedItem.HEAT_SIGNAL_RANK_FALLBACK, 0.35D);
        }
        return new HeatSignal(0D, 0D, HotspotFetchedItem.HEAT_SIGNAL_MISSING_METRIC, 0D);
    }

    private HotspotConfiguredRequest.Response loadResponse(HotspotConfiguredRequest request) {
        HotspotConfiguredRequest safeRequest = request == null ? HotspotConfiguredRequest.get("", "") : request;
        if (responseLoader != null) {
            HotspotConfiguredRequest.Response response = responseLoader.apply(safeRequest);
            return response == null ? new HotspotConfiguredRequest.Response("", Map.of()) : response;
        }
        return new HotspotConfiguredRequest.Response(bodyLoader.apply(safeRequest.url(), safeRequest.referer()), Map.of());
    }

    private Map<String, String> preflightRuntimeHeaders(JsonConfig config) {
        JsonNode preflight = config == null || config.rawConfig() == null ? null : config.rawConfig().get("preflight");
        if (preflight == null || !preflight.isObject()) {
            return Map.of();
        }
        String url = HotspotEndpointUrlRenderer.renderEndpointUrl(
                HotspotConfiguredEndpointResolver.resolveAnyConfiguredEndpointUrl(preflight),
                preflight,
                Instant.now().toEpochMilli()
        );
        if (url.isBlank()) {
            return Map.of();
        }
        HotspotConfiguredRequest preflightRequest = HotspotConfiguredRequest.fromJsonConfig(
                preflight,
                url,
                firstNotBlank(JsonPayloads.textField(preflight, "referer"), config.referer()),
                HotspotConfiguredPayloadReader.stringMapField(preflight, "headers")
        );
        HotspotConfiguredRequest.Response response = loadResponse(preflightRequest);
        LinkedHashMap<String, String> runtimeHeaders = new LinkedHashMap<>();
        if (preflight.path("captureCookies").asBoolean(false) || preflight.path("capture_cookies").asBoolean(false)) {
            String cookieHeader = capturedCookieHeader(response, textArrayField(preflight, "cookieNames", "cookie_names"));
            if (!cookieHeader.isBlank()) {
                runtimeHeaders.put("Cookie", cookieHeader);
            }
        }
        return runtimeHeaders;
    }

    private String capturedCookieHeader(HotspotConfiguredRequest.Response response, List<String> cookieNames) {
        LinkedHashMap<String, String> cookies = new LinkedHashMap<>();
        for (String header : response.headerValues("Set-Cookie")) {
            int pairEnd = header.indexOf(';');
            String pair = pairEnd < 0 ? header : header.substring(0, pairEnd);
            int separator = pair.indexOf('=');
            if (separator <= 0) {
                continue;
            }
            String name = pair.substring(0, separator).strip();
            String value = pair.substring(separator + 1).strip();
            if (!name.isBlank() && !value.isBlank()) {
                cookies.put(name, value);
            }
        }
        if (cookies.isEmpty()) {
            return "";
        }
        List<String> allowedNames = cookieNames == null ? List.of() : cookieNames;
        ArrayList<String> pairs = new ArrayList<>();
        cookies.forEach((name, value) -> {
            if (allowedNames.isEmpty() || allowedNames.contains(name)) {
                pairs.add(name + "=" + value);
            }
        });
        return String.join("; ", pairs);
    }

    private Map<String, String> signatureRuntimeHeaders(JsonNode config, long nowMillis) {
        String strategy = firstNotBlank(
                JsonPayloads.textField(config, "signatureStrategy"),
                JsonPayloads.textField(config, "signature_strategy"),
                JsonPayloads.textField(config, "runtimeHeaderStrategy"),
                JsonPayloads.textField(config, "runtime_header_strategy")
        ).strip().toLowerCase(Locale.ROOT);
        if (strategy.isBlank()) {
            return Map.of();
        }
        if (COOLAPK_SIGNATURE_TYPE.equals(strategy) || "coolapk".equals(strategy)) {
            return coolapkRuntimeHeaders(config, nowMillis);
        }
        if (XIAOHONGSHU_HOT_LIST_HEADER_STRATEGY.equals(strategy)) {
            return xiaohongshuHotListRuntimeHeaders();
        }
        return Map.of();
    }

    private Map<String, String> xiaohongshuHotListRuntimeHeaders() {
        LinkedHashMap<String, String> headers = new LinkedHashMap<>();
        headers.put(
                "User-Agent",
                "Mozilla/5.0 (iPhone; CPU iPhone OS 16_0 like Mac OS X) AppleWebKit/605.1.15 "
                        + "(KHTML, like Gecko) Mobile/15E148 MicroMessenger/8.0.7(0x18000733) "
                        + "NetType/WIFI Language/zh_CN"
        );
        headers.put("Referer", "https://app.xhs.cn/");
        headers.put("xy-direction", "22");
        headers.put(
                "shield",
                "XYAAAAAQAAAAEAAABTAAAAUzUWEe4xG1IYD9/c+qCLOlKGmTtFa+lG434Oe+FTRagxxoaz6rUWSZ3+juJYz8RZqct+oNMyZQxLEBaBEL+H3i0RhOBVGrauzVSARchIWFYwbwkV"
        );
        headers.put(
                "xy-platform-info",
                "platform=iOS&version=8.7&build=8070515&deviceId=C323D3A5-6A27-4CE6-AA0E-51C9D4C26A24"
                        + "&bundle=com.xingin.discover"
        );
        headers.put(
                "xy-common-params",
                "app_id=ECFAAF02&build=8070515&channel=AppStore&deviceId=C323D3A5-6A27-4CE6-AA0E-51C9D4C26A24"
                        + "&device_fingerprint=20230920120211bd7b71a80778509cf4211099ea911000010d2f20f6050264"
                        + "&device_fingerprint1=20230920120211bd7b71a80778509cf4211099ea911000010d2f20f6050264"
                        + "&device_model=phone&fid=1695182528-0-0-63b29d709954a1bb8c8733eb2fb58f29"
                        + "&gid=7dc4f3d168c355f1a886c54a898c6ef21fe7b9a847359afc77fc24ad"
                        + "&identifier_flag=0&lang=zh-Hans&launch_id=716882697&platform=iOS&project_id=ECFAAF"
                        + "&sid=session.1695189743787849952190&t=1695190591&teenager=0&tz=Asia/Shanghai"
                        + "&uis=light&version=8.7"
        );
        return headers;
    }

    private Map<String, String> coolapkRuntimeHeaders(JsonNode config, long nowMillis) {
        long nowSeconds = configuredLong(config, nowMillis / 1000L, "signatureNowSeconds", "signature_now_seconds");
        String deviceId = firstNotBlank(
                JsonPayloads.textField(config, "signatureDeviceId"),
                JsonPayloads.textField(config, "signature_device_id"),
                randomDeviceId()
        );
        String md5Now = HotspotPayloadDigest.hexDigest("MD5", String.valueOf(nowSeconds));
        String source = "token://com.coolapk.market/c67ef5943784d09750dcfbb31020f0ab?"
                + md5Now
                + "$"
                + deviceId
                + "&com.coolapk.market";
        String encoded = Base64.getEncoder().encodeToString(source.getBytes(StandardCharsets.UTF_8));
        String appToken = HotspotPayloadDigest.hexDigest("MD5", encoded) + deviceId + "0x" + Long.toHexString(nowSeconds);
        LinkedHashMap<String, String> headers = new LinkedHashMap<>();
        headers.put("X-Requested-With", "XMLHttpRequest");
        headers.put("X-App-Id", "com.coolapk.market");
        headers.put("X-App-Token", appToken);
        headers.put("X-Sdk-Int", "29");
        headers.put("X-Sdk-Locale", "zh-CN");
        headers.put("X-App-Version", "11.0");
        headers.put("X-Api-Version", "11");
        headers.put("X-App-Code", "2101202");
        headers.put(
                "User-Agent",
                "Dalvik/2.1.0 (Linux; U; Android 10; Redmi K30 5G MIUI/V12.0.3.0.QGICMXM) "
                        + "(#Build; Redmi; Redmi K30 5G; QKQ1.191222.002 test-keys; 10) +CoolMarket/11.0-2101202"
        );
        return headers;
    }

    private long configuredLong(JsonNode config, long fallback, String... fields) {
        for (String field : fields) {
            JsonNode value = config == null ? null : config.get(field);
            if (value == null || value.isMissingNode() || value.isNull()) {
                continue;
            }
            if (value.isNumber()) {
                return value.asLong();
            }
            try {
                return Long.parseLong(JsonPayloads.nodeText(value));
            } catch (NumberFormatException ignored) {
                return fallback;
            }
        }
        return fallback;
    }

    private List<String> textArrayField(JsonNode config, String... fields) {
        if (fields == null) {
            return List.of();
        }
        for (String field : fields) {
            JsonNode value = config == null ? null : config.get(field);
            if (value == null || value.isMissingNode() || value.isNull()) {
                continue;
            }
            if (value.isArray()) {
                ArrayList<String> result = new ArrayList<>();
                value.forEach(item -> {
                    String text = JsonPayloads.nodeText(item);
                    if (!text.isBlank()) {
                        result.add(text);
                    }
                });
                return result;
            }
            String text = JsonPayloads.nodeText(value);
            if (!text.isBlank()) {
                return List.of(text);
            }
        }
        return List.of();
    }

    private String randomDeviceId() {
        return UUID.randomUUID().toString();
    }

    private JsonNode configuredItemsNode(JsonNode root, JsonConfig config) {
        String template = JsonPayloads.valueOrEmpty(config.itemsPathTemplate()).strip();
        if (!template.isBlank()) {
            String value = configuredJsonText(root, config.itemsPathValuePath());
            String renderedPath = renderValueTemplate(template, value);
            if (!renderedPath.isBlank()) {
                return HotspotJsonPathReader.firstNode(root, renderedPath);
            }
        }
        return HotspotJsonPathReader.firstNode(root, config.itemsPath());
    }

    private List<ConfiguredJsonItem> configuredJsonItems(JsonNode root, JsonNode items, JsonConfig config) {
        List<ConfiguredJsonItem> baseItems = configuredJsonItems(items);
        String itemPathTemplate = JsonPayloads.valueOrEmpty(config.itemPathTemplate()).strip();
        if (itemPathTemplate.isBlank()) {
            return baseItems;
        }
        ArrayList<ConfiguredJsonItem> result = new ArrayList<>();
        for (ConfiguredJsonItem baseItem : baseItems) {
            String ref = firstNotBlank(configuredJsonText(baseItem.node(), JsonPayloads.blankDefault(config.itemRefPath(), "id")), baseItem.objectKey());
            JsonNode resolved = ref.isBlank() ? null : HotspotJsonPathReader.selectPath(root, renderValueTemplate(itemPathTemplate, ref));
            if (resolved != null && !resolved.isMissingNode() && !resolved.isNull()) {
                result.add(new ConfiguredJsonItem(resolved, ref));
            } else {
                result.add(baseItem);
            }
        }
        return result;
    }

    private List<ConfiguredJsonItem> configuredJsonItems(JsonNode items) {
        if (items == null || items.isMissingNode() || items.isNull()) {
            return List.of();
        }
        ArrayList<ConfiguredJsonItem> result = new ArrayList<>();
        if (items.isArray()) {
            items.forEach(item -> result.add(new ConfiguredJsonItem(item, "")));
            return result;
        }
        if (items.isObject()) {
            items.fields().forEachRemaining(entry -> result.add(new ConfiguredJsonItem(entry.getValue(), entry.getKey())));
        }
        return result;
    }

    private String renderValueTemplate(String template, String value) {
        String cleanTemplate = JsonPayloads.valueOrEmpty(template).strip();
        String cleanValue = JsonPayloads.valueOrEmpty(value).strip();
        if (cleanTemplate.isBlank() || cleanValue.isBlank()) {
            return "";
        }
        return cleanTemplate
                .replace("{value}", cleanValue)
                .replace("{id}", cleanValue)
                .replace("{urlEncode:value}", URLEncoder.encode(cleanValue, StandardCharsets.UTF_8))
                .replace("{urlEncode:id}", URLEncoder.encode(cleanValue, StandardCharsets.UTF_8));
    }

    private boolean shouldExcludeJsonItem(JsonNode item, JsonConfig config) {
        String path = JsonPayloads.valueOrEmpty(config.excludePath()).strip();
        String expected = JsonPayloads.valueOrEmpty(config.excludeContains()).strip();
        if (!path.isBlank() && !expected.isBlank() && jsonNodeContains(HotspotJsonPathReader.selectPath(item, path), expected)) {
            return true;
        }
        for (ConfiguredExcludeRule rule : config.excludeRules()) {
            JsonNode value = HotspotJsonPathReader.selectPath(item, rule.path());
            if (!rule.equals().isBlank() && jsonNodeEquals(value, rule.equals())) {
                return true;
            }
            if (!rule.contains().isBlank() && jsonNodeContains(value, rule.contains())) {
                return true;
            }
        }
        return false;
    }

    private boolean jsonNodeEquals(JsonNode value, String expected) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return false;
        }
        if (value.isArray()) {
            for (JsonNode child : value) {
                if (JsonPayloads.nodeText(child).equals(expected)) {
                    return true;
                }
            }
            return false;
        }
        return JsonPayloads.nodeText(value).equals(expected);
    }

    private boolean jsonNodeContains(JsonNode value, String expected) {
        if (value == null || value.isMissingNode() || value.isNull()) {
            return false;
        }
        if (value.isArray()) {
            for (JsonNode child : value) {
                if (jsonNodeContains(child, expected)) {
                    return true;
                }
            }
            return false;
        }
        return JsonPayloads.nodeText(value).contains(expected);
    }

    private String itemUrl(JsonNode item, JsonConfig config) {
        String url = firstNotBlank(
                configuredJsonText(item, config.urlPath()),
                renderJsonTemplate(item, config.urlTemplate()),
                configuredJsonText(item, "url", "link", "href")
        );
        return HotspotUrlNormalizer.normalize(url, config.referer(), config.endpointUrl());
    }

    private String imageUrl(JsonNode item, JsonConfig config) {
        String url = firstNotBlank(
                configuredJsonText(item, config.imagePath(), "imageUrl", "image", "cover", "thumbnail"),
                renderJsonTemplate(item, config.imageUrlTemplate())
        );
        return HotspotUrlNormalizer.normalize(url, config.referer(), config.endpointUrl());
    }

    private ItemDetailContent loadItemDetailContent(JsonNode item, JsonConfig config) {
        JsonNode detail = config.itemDetailRequest();
        if (detail == null || !detail.isObject()) {
            return ItemDetailContent.empty();
        }
        String endpointUrl = renderJsonTemplate(item, firstNotBlank(
                JsonPayloads.textField(detail, "apiUrlTemplate"),
                JsonPayloads.textField(detail, "api_url_template"),
                JsonPayloads.textField(detail, "urlTemplate"),
                JsonPayloads.textField(detail, "url_template"),
                JsonPayloads.textField(detail, "apiUrl"),
                JsonPayloads.textField(detail, "url")
        ));
        endpointUrl = HotspotUrlNormalizer.normalize(endpointUrl, config.referer(), config.endpointUrl());
        if (endpointUrl.isBlank()) {
            return ItemDetailContent.empty();
        }
        try {
            long nowMillis = Instant.now().toEpochMilli();
            String referer = firstNotBlank(JsonPayloads.textField(detail, "referer"), config.referer());
            HotspotConfiguredRequest request = HotspotConfiguredRequest.fromJsonConfig(
                    detail,
                    endpointUrl,
                    referer,
                    HotspotConfiguredPayloadReader.renderedStringMapField(
                            detail,
                            nowMillis,
                            HotspotRuntimeContext.empty(),
                            "headers"
                    ),
                    nowMillis,
                    HotspotRuntimeContext.empty()
            );
            String body = JsonPayloads.valueOrEmpty(loadResponse(request).body()).strip();
            JsonNode root = JsonPayloads.parseJson(body);
            if (root == null || root.isMissingNode() || root.isNull()) {
                return ItemDetailContent.empty();
            }
            return new ItemDetailContent(
                    configuredJsonText(root, firstNotBlank(
                            JsonPayloads.textField(detail, "contentPath"),
                            JsonPayloads.textField(detail, "content_path")
                    )),
                    firstNotBlank(
                            JsonPayloads.textField(detail, "contentFormat"),
                            JsonPayloads.textField(detail, "content_format")
                    ),
                    configuredJsonText(root, firstNotBlank(
                            JsonPayloads.textField(detail, "summaryPath"),
                            JsonPayloads.textField(detail, "summary_path")
                    )),
                    configuredJsonText(root, firstNotBlank(
                            JsonPayloads.textField(detail, "authorPath"),
                            JsonPayloads.textField(detail, "author_path")
                    )),
                    HotspotUrlNormalizer.normalize(configuredJsonText(root, firstNotBlank(
                            JsonPayloads.textField(detail, "imagePath"),
                            JsonPayloads.textField(detail, "image_path")
                    )), referer, endpointUrl),
                    configuredJsonText(root, firstNotBlank(
                            JsonPayloads.textField(detail, "sourceUpdatedAtPath"),
                            JsonPayloads.textField(detail, "source_updated_at_path")
                    ))
            );
        } catch (RuntimeException ignored) {
            return ItemDetailContent.empty();
        }
    }

    private int itemDetailRequestLimit(JsonNode detail, int itemCount) {
        if (detail == null || !detail.isObject()) {
            return 0;
        }
        int configured = Math.max(
                JsonPayloads.intField(detail, "maxRequests"),
                JsonPayloads.intField(detail, "max_requests")
        );
        return Math.min(Math.max(configured, 1), Math.max(itemCount, 1));
    }

    private JsonNode firstExistingObject(JsonNode root, String... names) {
        if (root == null || names == null) {
            return null;
        }
        for (String name : names) {
            JsonNode value = root.get(name);
            if (value != null && value.isObject()) {
                return value;
            }
        }
        return null;
    }

    private int rankNo(JsonNode item, JsonConfig config, int fallbackRank) {
        double rank = firstJsonNumber(item, config.rankPath(), "rankNo", "rank_no", "rank", "position", "index", "order");
        return rank <= 0D ? Math.max(fallbackRank, 1) : Math.max((int) Math.round(rank), 1);
    }

    private String metricJson(JsonNode item, JsonConfig config) {
        ObjectNode result = JsonPayloads.objectNode();
        if (config.metricPaths().isEmpty()) {
            putMetricNode(result, "hot", HotspotJsonPathReader.firstNode(item, firstNotBlank(config.hotPath(), "hot|score|heat|views")), true);
            return JsonPayloads.toJsonString(result);
        }
        config.metricPaths().forEach((name, path) -> putMetricNode(result, name, HotspotJsonPathReader.firstNode(item, path), true));
        return JsonPayloads.toJsonString(result);
    }

    private void putMetricNode(ObjectNode result, String name, JsonNode value, boolean parseTextNumber) {
        String cleanName = JsonPayloads.valueOrEmpty(name).strip();
        if (result == null || cleanName.isBlank() || value == null || value.isMissingNode() || value.isNull()) {
            return;
        }
        if (value.isNumber() || value.isBoolean() || value.isObject() || value.isArray()) {
            result.set(cleanName, value.deepCopy());
            return;
        }
        String text = HotspotJsonPathReader.firstScalarText(value);
        if (text.isBlank()) {
            return;
        }
        if (parseTextNumber && HotspotMetricTextParser.shouldParseTextNumberMetric(cleanName, text)) {
            if (HotspotMetricTextParser.putNumberMetricText(result, cleanName, text)) {
                return;
            }
        }
        result.put(cleanName, text);
    }

    private String configuredJsonText(JsonNode node, String... paths) {
        for (String path : paths) {
            for (String candidatePath : HotspotJsonPathReader.pathCandidates(path)) {
                JsonPathExpression expression = jsonPathExpression(candidatePath);
                String text = HotspotJsonPathReader.firstScalarText(HotspotJsonPathReader.selectPath(node, expression.path()));
                if (!text.isBlank()) {
                    return applyJsonPathTransform(text, expression.transform());
                }
            }
        }
        return "";
    }

    private String joinedConfiguredJsonText(JsonNode node, List<String> paths) {
        if (paths == null || paths.isEmpty()) {
            return "";
        }
        LinkedHashSet<String> values = new LinkedHashSet<>();
        for (String path : paths) {
            String value = configuredJsonText(node, path);
            if (!value.isBlank()) {
                values.add(value.strip());
            }
        }
        return String.join("\n", values);
    }

    private double firstJsonNumber(JsonNode node, String... paths) {
        for (String path : paths) {
            for (String candidatePath : HotspotJsonPathReader.pathCandidates(path)) {
                JsonNode value = HotspotJsonPathReader.selectPath(node, candidatePath);
                if (value == null || value.isMissingNode() || value.isNull()) {
                    continue;
                }
                if (value.isNumber()) {
                    return value.asDouble();
                }
                double number = HotspotMetricTextParser.firstNumber(value.asText());
                if (number > 0D) {
                    return number;
                }
            }
        }
        return 0D;
    }

    private JsonPathExpression jsonPathExpression(String path) {
        String cleanPath = JsonPayloads.valueOrEmpty(path).strip();
        int transformIndex = cleanPath.indexOf(':');
        if (transformIndex <= 0) {
            return new JsonPathExpression("", cleanPath);
        }
        String transform = cleanPath.substring(0, transformIndex).strip();
        if (!isSupportedJsonPathTransform(transform)) {
            return new JsonPathExpression("", cleanPath);
        }
        return new JsonPathExpression(transform, cleanPath.substring(transformIndex + 1).strip());
    }

    private boolean isSupportedJsonPathTransform(String transform) {
        return "urlDecode".equalsIgnoreCase(transform)
                || "url_decode".equalsIgnoreCase(transform)
                || "htmlDecode".equalsIgnoreCase(transform)
                || "html_decode".equalsIgnoreCase(transform)
                || "stripHtml".equalsIgnoreCase(transform)
                || "strip_html".equalsIgnoreCase(transform);
    }

    private String applyJsonPathTransform(String value, String transform) {
        String text = JsonPayloads.valueOrEmpty(value);
        String cleanTransform = JsonPayloads.valueOrEmpty(transform).strip();
        if (cleanTransform.isBlank()) {
            return text;
        }
        if ("urlDecode".equalsIgnoreCase(cleanTransform) || "url_decode".equalsIgnoreCase(cleanTransform)) {
            return decodeUrlComponent(text);
        }
        if ("htmlDecode".equalsIgnoreCase(cleanTransform) || "html_decode".equalsIgnoreCase(cleanTransform)) {
            return HotspotTextSanitizer.htmlUnescape(text);
        }
        if ("stripHtml".equalsIgnoreCase(cleanTransform) || "strip_html".equalsIgnoreCase(cleanTransform)) {
            return HotspotTextSanitizer.cleanHtmlText(text);
        }
        return text;
    }

    private String decodeUrlComponent(String value) {
        try {
            return URLDecoder.decode(JsonPayloads.valueOrEmpty(value), StandardCharsets.UTF_8).strip();
        } catch (Exception ignored) {
            return JsonPayloads.valueOrEmpty(value).strip();
        }
    }

    private String applyFirstGroupRegex(String value, String regex) {
        String text = JsonPayloads.valueOrEmpty(value);
        String cleanRegex = JsonPayloads.valueOrEmpty(regex).strip();
        if (text.isBlank() || cleanRegex.isBlank()) {
            return text;
        }
        try {
            Matcher matcher = Pattern.compile(cleanRegex, Pattern.DOTALL).matcher(text);
            if (!matcher.find()) {
                return text;
            }
            return JsonPayloads.valueOrEmpty(matcher.groupCount() >= 1 ? matcher.group(1) : matcher.group()).strip();
        } catch (Exception ignored) {
            return text;
        }
    }

    private String cleanJsonBody(String body, JsonConfig config) {
        String text = JsonPayloads.valueOrEmpty(body).replaceFirst("^\\uFEFF", "");
        text = removeRegex(text, config.bodyPrefixRegex());
        text = removeRegex(text, config.bodySuffixRegex());
        text = configuredJsonScriptPayload(text, config.jsonScriptSelector());
        return configuredJsonPayload(text.strip(), config);
    }

    private String configuredJsonScriptPayload(String body, String selector) {
        String cleanSelector = JsonPayloads.valueOrEmpty(selector).strip();
        if (cleanSelector.isBlank()) {
            return body;
        }
        Element script = HotspotSelectorCache.selectFirst(Jsoup.parse(body), cleanSelector);
        if (script == null) {
            return body;
        }
        return firstNotBlank(script.data(), script.html(), script.text());
    }

    private String configuredJsonPayload(String text, JsonConfig config) {
        String cleanText = JsonPayloads.valueOrEmpty(text).strip();
        if (cleanText.isBlank() || JsonPayloads.parseJson(cleanText) != null) {
            return cleanText;
        }
        for (int index = 0; index < cleanText.length(); index++) {
            char current = cleanText.charAt(index);
            if (current != '{' && current != '[') {
                continue;
            }
            if (!canStartEmbeddedJsonPayload(cleanText, index)) {
                continue;
            }
            String candidate = balancedJsonPayload(cleanText, index);
            JsonNode parsed = JsonPayloads.parseJson(candidate);
            if (!candidate.isBlank() && embeddedJsonMatchesSourcePath(parsed, config)) {
                return candidate;
            }
        }
        return cleanText;
    }

    private boolean embeddedJsonMatchesSourcePath(JsonNode parsed, JsonConfig config) {
        if (parsed == null || parsed.isMissingNode() || parsed.isNull()) {
            return false;
        }
        String itemsPath = config == null ? "" : JsonPayloads.valueOrEmpty(config.itemsPath()).strip();
        if (itemsPath.isBlank()) {
            return embeddedJsonLooksLikeConfiguredItem(parsed, config);
        }
        JsonNode items = HotspotJsonPathReader.firstNode(parsed, itemsPath);
        return items != null && !items.isMissingNode() && !items.isNull();
    }

    private boolean embeddedJsonLooksLikeConfiguredItem(JsonNode parsed, JsonConfig config) {
        if (config == null || parsed == null || parsed.isMissingNode() || parsed.isNull()) {
            return false;
        }
        for (ConfiguredJsonItem configuredItem : configuredJsonItems(parsed)) {
            if (configuredJsonItemLooksLikeSourceItem(configuredItem.node(), config)) {
                return true;
            }
        }
        return configuredJsonItemLooksLikeSourceItem(parsed, config);
    }

    private boolean configuredJsonItemLooksLikeSourceItem(JsonNode item, JsonConfig config) {
        if (item == null || item.isMissingNode() || item.isNull() || !item.isObject()) {
            return false;
        }
        return configuredJsonPathExists(item, config.titlePath())
                || configuredJsonPathExists(item, config.externalIdPath())
                || configuredJsonPathExists(item, config.hotPath())
                || configuredJsonPathExists(item, config.publishedAtPath())
                || configuredJsonPathExists(item, config.summaryPath());
    }

    private boolean configuredJsonPathExists(JsonNode item, String path) {
        if (JsonPayloads.valueOrEmpty(path).strip().isBlank()) {
            return false;
        }
        JsonNode value = HotspotJsonPathReader.firstNode(item, path);
        return value != null && !value.isMissingNode() && !value.isNull();
    }

    private boolean canStartEmbeddedJsonPayload(String text, int index) {
        char previous = previousNonWhitespace(text, index);
        return previous == 0
                || previous == '('
                || previous == '='
                || previous == ':'
                || previous == ','
                || previous == '>';
    }

    private char previousNonWhitespace(String text, int index) {
        for (int i = index - 1; i >= 0; i--) {
            char current = text.charAt(i);
            if (!Character.isWhitespace(current)) {
                return current;
            }
        }
        return 0;
    }

    private String balancedJsonPayload(String text, int startIndex) {
        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        char stringQuote = 0;
        for (int i = startIndex; i < text.length(); i++) {
            char current = text.charAt(i);
            if (inString) {
                if (escaped) {
                    escaped = false;
                    continue;
                }
                if (current == '\\') {
                    escaped = true;
                    continue;
                }
                if (current == stringQuote) {
                    inString = false;
                }
                continue;
            }
            if (current == '"' || current == '\'') {
                inString = true;
                stringQuote = current;
                continue;
            }
            if (current == '{' || current == '[') {
                depth++;
                continue;
            }
            if (current == '}' || current == ']') {
                depth--;
                if (depth == 0) {
                    return text.substring(startIndex, i + 1).strip();
                }
                if (depth < 0) {
                    return "";
                }
            }
        }
        return "";
    }

    private String removeRegex(String value, String regex) {
        String cleanRegex = JsonPayloads.valueOrEmpty(regex).strip();
        if (cleanRegex.isBlank()) {
            return value;
        }
        try {
            return Pattern.compile(cleanRegex, Pattern.DOTALL).matcher(JsonPayloads.valueOrEmpty(value)).replaceFirst("");
        } catch (Exception ignored) {
            return value;
        }
    }

    private String renderJsonTemplate(JsonNode node, String template) {
        String cleanTemplate = JsonPayloads.valueOrEmpty(template).strip();
        if (cleanTemplate.isBlank()) {
            return "";
        }
        Matcher matcher = JSON_TEMPLATE_PLACEHOLDER_PATTERN.matcher(cleanTemplate);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String value = renderJsonTemplatePlaceholder(node, matcher.group(1));
            if (value.isBlank()) {
                return "";
            }
            matcher.appendReplacement(result, Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }

    private String renderJsonTemplatePlaceholder(JsonNode node, String placeholder) {
        String cleanPlaceholder = JsonPayloads.valueOrEmpty(placeholder).strip();
        if (cleanPlaceholder.isBlank()) {
            return "";
        }
        int transformIndex = cleanPlaceholder.indexOf(':');
        String transform = transformIndex < 0 ? "" : cleanPlaceholder.substring(0, transformIndex).strip();
        String path = transformIndex < 0 ? cleanPlaceholder : cleanPlaceholder.substring(transformIndex + 1).strip();
        String value = configuredJsonText(node, path);
        if (value.isBlank()) {
            return "";
        }
        if (transform.isBlank()) {
            return value;
        }
        if ("urlEncode".equalsIgnoreCase(transform) || "url_encode".equalsIgnoreCase(transform)) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }
        return applyJsonPathTransform(value, transform);
    }

    private String renderClsSignedUrl(String endpointUrl, Map<String, String> configuredQueryParams) {
        HotspotEndpointUrlRenderer.UrlParts parts = HotspotEndpointUrlRenderer.splitUrlParts(endpointUrl);
        TreeMap<String, String> params = new TreeMap<>(parts.queryParams());
        params.putAll(CLS_BASE_QUERY_PARAMS);
        if (configuredQueryParams != null) {
            params.putAll(configuredQueryParams);
        }
        String sortedQuery = HotspotEndpointUrlRenderer.queryString(params);
        String sign = HotspotPayloadDigest.hexDigest("MD5", HotspotPayloadDigest.hexDigest("SHA-1", sortedQuery));
        return parts.baseUrl() + "?" + sortedQuery + "&sign=" + URLEncoder.encode(sign, StandardCharsets.UTF_8) + parts.fragment();
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String text = JsonPayloads.valueOrEmpty(value).strip();
            if (!text.isBlank()) {
                return text;
            }
        }
        return "";
    }

    private record JsonConfig(
            JsonNode rawConfig,
            String endpointUrl,
            String sourceName,
            String referer,
            HotspotSourceConfigContext sourceContext,
            String itemsPath,
            String externalIdPath,
            String rankPath,
            String titlePath,
            String urlPath,
            String urlTemplate,
            String mobileUrlPath,
            String summaryPath,
            String contentPath,
            List<String> contentJoinPaths,
            String contentFormat,
            String contentTemplate,
            boolean contentAllowsTitleEquivalent,
            String sourceUpdatedAtPath,
            String sourceLifecyclePath,
            String deletedPath,
            String retractedPath,
            List<String> deletedValues,
            List<String> retractedValues,
            String imagePath,
            String imageUrlTemplate,
            String authorPath,
            String hotPath,
            String rawHeatTextPath,
            Map<String, String> metricPaths,
            String publishedAtPath,
            String bodyPrefixRegex,
            String bodySuffixRegex,
            String jsonScriptSelector,
            HotspotConfiguredRequest request,
            String itemsPathValuePath,
            String itemsPathTemplate,
            String itemRefPath,
            String itemPathTemplate,
            String titleRegex,
            String summaryRegex,
            String excludePath,
            String excludeContains,
            List<ConfiguredExcludeRule> excludeRules,
            JsonNode itemDetailRequest
    ) {
    }

    private record ItemDetailContent(
            String content,
            String contentFormat,
            String summary,
            String author,
            String imageUrl,
            String sourceUpdatedAt
    ) {
        private static ItemDetailContent empty() {
            return new ItemDetailContent("", "", "", "", "", "");
        }
    }

    private record ConfiguredJsonItem(JsonNode node, String objectKey) {
    }

    private record ConfiguredExcludeRule(String path, String equals, String contains) {
    }

    private record JsonPathExpression(String transform, String path) {
    }

    private record FetchPayload(List<HotspotFetchedItem> items, String payloadDigest, String diagnosticJson) {
    }

    private record PaginationConfig(
            boolean enabled,
            int startPage,
            int maxPages,
            String cursorVariable,
            String startCursor,
            String nextCursorPath,
            String hasMorePath,
            boolean stopWhenEmpty
    ) {

        private static PaginationConfig disabled() {
            return new PaginationConfig(false, 1, 1, "cursor", "", "", "", false);
        }

        private boolean cursorEnabled() {
            return !JsonPayloads.valueOrEmpty(nextCursorPath).strip().isBlank()
                    || !JsonPayloads.valueOrEmpty(startCursor).strip().isBlank();
        }
    }

    private record HeatSignal(double hot, double rawHeatValue, String type, double confidence) {
    }

    private record AdapterHandoff(boolean required, String blockedStage, String message, String diagnosticJson) {

        private static AdapterHandoff none() {
            return new AdapterHandoff(false, "", "", "{}");
        }
    }

}
