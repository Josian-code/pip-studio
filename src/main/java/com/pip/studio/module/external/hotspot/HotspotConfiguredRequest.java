package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 配置化热点渠道的标准 HTTP 请求描述，统一承载公开 GET / POST 元数据。
 *
 * @param url         请求地址
 * @param referer     来源页
 * @param headers     公开请求头
 * @param runtimeHeaders 运行时派生请求头，只允许由 adapter 内部生成，不来自静态渠道配置
 * @param method      HTTP 方法
 * @param body        请求体
 * @param contentType 请求体类型
 * @param trustedPrivateNetworkOrigin 系统运行时注入的可信内网 Provider Origin
 * @param trustedProviderResponseTimeoutMillis 可信 Provider 响应超时，普通请求为 0
 * @param trustedProviderRequestTimeoutMillis 可信 Provider 总截止时间，普通请求为 0
 * @param maxResponseBytes 系统渠道显式声明的响应体上限，0 表示使用全局默认值
 */
record HotspotConfiguredRequest(
        String url,
        String referer,
        Map<String, String> headers,
        Map<String, String> runtimeHeaders,
        String method,
        String body,
        String contentType,
        String trustedPrivateNetworkOrigin,
        int trustedProviderResponseTimeoutMillis,
        int trustedProviderRequestTimeoutMillis,
        int maxResponseBytes
) {

    /**
     * 可信 Provider 单次请求允许的最大技术超时，避免错误配置长期占用共享抓取资源。
     */
    private static final int MAX_TRUSTED_PROVIDER_TIMEOUT_MILLIS = 120000;
    /**
     * 单渠道响应体上限的硬边界，避免大 Feed 配置无限占用堆内存。
     */
    private static final int MAX_CONFIGURED_RESPONSE_BYTES = 32 * 1024 * 1024;

    public HotspotConfiguredRequest {
        url = JsonPayloads.valueOrEmpty(url).strip();
        referer = JsonPayloads.valueOrEmpty(referer).strip();
        headers = immutableHeaders(headers);
        runtimeHeaders = immutableHeaders(runtimeHeaders);
        method = "POST".equalsIgnoreCase(JsonPayloads.valueOrEmpty(method).strip()) ? "POST" : "GET";
        body = JsonPayloads.valueOrEmpty(body);
        contentType = JsonPayloads.valueOrEmpty(contentType).strip();
        trustedPrivateNetworkOrigin = JsonPayloads.valueOrEmpty(trustedPrivateNetworkOrigin).strip();
        trustedProviderResponseTimeoutMillis = normalizedTrustedTimeout(
                trustedProviderResponseTimeoutMillis
        );
        trustedProviderRequestTimeoutMillis = normalizedTrustedTimeout(
                trustedProviderRequestTimeoutMillis
        );
        maxResponseBytes = maxResponseBytes <= 0
                ? 0
                : Math.min(maxResponseBytes, MAX_CONFIGURED_RESPONSE_BYTES);
    }

    public HotspotConfiguredRequest(
            String url,
            String referer,
            Map<String, String> headers,
            Map<String, String> runtimeHeaders,
            String method,
            String body,
            String contentType,
            String trustedPrivateNetworkOrigin,
            int trustedProviderResponseTimeoutMillis,
            int trustedProviderRequestTimeoutMillis
    ) {
        this(
                url,
                referer,
                headers,
                runtimeHeaders,
                method,
                body,
                contentType,
                trustedPrivateNetworkOrigin,
                trustedProviderResponseTimeoutMillis,
                trustedProviderRequestTimeoutMillis,
                0
        );
    }

    public HotspotConfiguredRequest(
            String url,
            String referer,
            Map<String, String> headers,
            Map<String, String> runtimeHeaders,
            String method,
            String body,
            String contentType
    ) {
        this(url, referer, headers, runtimeHeaders, method, body, contentType, "", 0, 0);
    }

    /**
     * 构造公开 GET 请求。
     *
     * @param url     请求地址
     * @param referer 来源页
     * @return 请求描述
     */
    public static HotspotConfiguredRequest get(String url, String referer) {
        return get(url, referer, Map.of());
    }

    /**
     * 构造带公开 Header 的 GET 请求。
     *
     * @param url     请求地址
     * @param referer 来源页
     * @param headers 公开请求头
     * @return 请求描述
     */
    public static HotspotConfiguredRequest get(String url, String referer, Map<String, String> headers) {
        return new HotspotConfiguredRequest(url, referer, headers, Map.of(), "GET", "", "", "", 0, 0);
    }

    /**
     * 从 JSON API 渠道配置构造请求，统一处理 method、body、formBody 和 contentType。
     *
     * @param config      渠道配置
     * @param endpointUrl 请求地址
     * @param referer     来源页
     * @param headers     公开请求头
     * @return 请求描述
     */
    public static HotspotConfiguredRequest fromJsonConfig(
            JsonNode config,
            String endpointUrl,
            String referer,
            Map<String, String> headers
    ) {
        String requestMethod = requestMethod(config);
        long nowMillis = Instant.now().toEpochMilli();
        String requestBody = requestBody(config, nowMillis, null);
        String requestContentType = requestContentType(config, requestMethod);
        return new HotspotConfiguredRequest(
                endpointUrl,
                referer,
                headers,
                Map.of(),
                requestMethod,
                requestBody,
                requestContentType,
                "",
                0,
                0
        );
    }

    static HotspotConfiguredRequest fromJsonConfig(
            JsonNode config,
            String endpointUrl,
            String referer,
            Map<String, String> headers,
            long nowMillis,
            HotspotEndpointUrlRenderer.HotspotRuntimeContext context
    ) {
        String requestMethod = requestMethod(config);
        String requestBody = requestBody(config, nowMillis, context);
        String requestContentType = requestContentType(config, requestMethod);
        return new HotspotConfiguredRequest(
                endpointUrl,
                referer,
                headers,
                Map.of(),
                requestMethod,
                requestBody,
                requestContentType,
                "",
                0,
                0
        );
    }

    /**
     * 追加运行时派生请求头。运行时请求头只由受控 adapter 能力生成，不能从静态 rawConfigJson 直接传入。
     *
     * @param extraRuntimeHeaders 运行时请求头
     * @return 新请求描述
     */
    public HotspotConfiguredRequest withRuntimeHeaders(Map<String, String> extraRuntimeHeaders) {
        LinkedHashMap<String, String> result = new LinkedHashMap<>(runtimeHeaders);
        immutableHeaders(extraRuntimeHeaders).forEach(result::put);
        return new HotspotConfiguredRequest(
                url,
                referer,
                headers,
                result,
                method,
                body,
                contentType,
                trustedPrivateNetworkOrigin,
                trustedProviderResponseTimeoutMillis,
                trustedProviderRequestTimeoutMillis,
                maxResponseBytes
        );
    }

    /**
     * 绑定系统运行时确认的可信内网 Provider Origin。
     *
     * @param origin 可信 Provider Origin
     * @return 新请求描述
     */
    public HotspotConfiguredRequest withTrustedPrivateNetworkOrigin(String origin) {
        return new HotspotConfiguredRequest(
                url,
                referer,
                headers,
                runtimeHeaders,
                method,
                body,
                contentType,
                origin,
                trustedProviderResponseTimeoutMillis,
                trustedProviderRequestTimeoutMillis,
                maxResponseBytes
        );
    }

    /**
     * 绑定系统运行时确认的可信 Provider Origin 和独立超时预算。
     *
     * @param origin                可信 Provider Origin
     * @param responseTimeoutMillis 响应超时，单位毫秒
     * @param requestTimeoutMillis  总截止时间，单位毫秒
     * @return 新请求描述
     */
    public HotspotConfiguredRequest withTrustedProviderRuntime(
            String origin,
            int responseTimeoutMillis,
            int requestTimeoutMillis
    ) {
        return new HotspotConfiguredRequest(
                url,
                referer,
                headers,
                runtimeHeaders,
                method,
                body,
                contentType,
                origin,
                responseTimeoutMillis,
                requestTimeoutMillis,
                maxResponseBytes
        );
    }

    /**
     * 为已审核的系统渠道绑定独立响应体预算。
     *
     * @param responseBytes 最大响应体字节数，非正数表示使用全局默认值
     * @return 新请求描述
     */
    public HotspotConfiguredRequest withMaxResponseBytes(int responseBytes) {
        return new HotspotConfiguredRequest(
                url,
                referer,
                headers,
                runtimeHeaders,
                method,
                body,
                contentType,
                trustedPrivateNetworkOrigin,
                trustedProviderResponseTimeoutMillis,
                trustedProviderRequestTimeoutMillis,
                responseBytes
        );
    }

    private static int normalizedTrustedTimeout(int timeoutMillis) {
        return timeoutMillis <= 0
                ? 0
                : Math.min(timeoutMillis, MAX_TRUSTED_PROVIDER_TIMEOUT_MILLIS);
    }

    private static String requestMethod(JsonNode config) {
        String method = firstNotBlank(
                JsonPayloads.textField(config, "method"),
                JsonPayloads.textField(config, "requestMethod"),
                JsonPayloads.textField(config, "request_method"),
                JsonPayloads.textField(config, "httpMethod"),
                JsonPayloads.textField(config, "http_method")
        ).strip().toUpperCase(Locale.ROOT);
        return "POST".equals(method) ? "POST" : "GET";
    }

    private static String requestBody(
            JsonNode config,
            long nowMillis,
            HotspotEndpointUrlRenderer.HotspotRuntimeContext context
    ) {
        JsonNode formBody = HotspotConfiguredPayloadReader.firstObjectField(config, "formBody", "form_body");
        if (formBody != null) {
            return formBody(formBody, nowMillis, context);
        }
        JsonNode body = HotspotConfiguredPayloadReader.firstExistingField(config, "body", "requestBody", "request_body", "jsonBody", "json_body");
        if (body == null || body.isMissingNode() || body.isNull()) {
            return "";
        }
        String text = body.isTextual() ? body.asText() : JsonPayloads.toJsonString(body);
        return HotspotEndpointUrlRenderer.renderRuntimeText(text, nowMillis, context);
    }

    private static String requestContentType(JsonNode config, String requestMethod) {
        String contentType = firstNotBlank(
                JsonPayloads.textField(config, "contentType"),
                JsonPayloads.textField(config, "content_type"),
                JsonPayloads.textField(config, "requestContentType"),
                JsonPayloads.textField(config, "request_content_type")
        );
        if (!contentType.isBlank()) {
            return contentType;
        }
        if (HotspotConfiguredPayloadReader.firstObjectField(config, "formBody", "form_body") != null) {
            return "application/x-www-form-urlencoded; charset=utf-8";
        }
        return "POST".equals(requestMethod) ? "application/json; charset=utf-8" : "";
    }

    private static String formBody(
            JsonNode formBody,
            long nowMillis,
            HotspotEndpointUrlRenderer.HotspotRuntimeContext context
    ) {
        if (formBody == null || !formBody.isObject()) {
            return "";
        }
        LinkedHashMap<String, String> params = new LinkedHashMap<>();
        formBody.fields().forEachRemaining(entry -> {
            String name = JsonPayloads.valueOrEmpty(entry.getKey()).strip();
            String value = HotspotEndpointUrlRenderer.renderRuntimeText(JsonPayloads.nodeText(entry.getValue()), nowMillis, context).strip();
            if (!name.isBlank()) {
                params.put(name, value);
            }
        });
        return HotspotEndpointUrlRenderer.queryString(params);
    }

    private static Map<String, String> immutableHeaders(Map<String, String> headers) {
        if (headers == null || headers.isEmpty()) {
            return Map.of();
        }
        LinkedHashMap<String, String> result = new LinkedHashMap<>();
        headers.forEach((name, value) -> {
            String cleanName = JsonPayloads.valueOrEmpty(name).strip();
            String cleanValue = JsonPayloads.valueOrEmpty(value).strip();
            if (!cleanName.isBlank() && !cleanValue.isBlank()) {
                result.put(cleanName, cleanValue);
            }
        });
        return result.isEmpty() ? Map.of() : Collections.unmodifiableMap(result);
    }

    private static String firstNotBlank(String... values) {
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

    /**
     * 配置化热点渠道 HTTP 响应。协议解析器优先读取原始字节，只有文本解析器需要时才按 Content-Type 解码。
     *
     * @param bodyBytes      原始响应字节
     * @param statusCode     HTTP 状态码
     * @param headers        响应头
     * @param finalUrl       完成受控重定向后的最终请求地址
     * @param durationMillis 请求总耗时，单位毫秒
     * @param redirectChain  受控重定向链
     */
    public record Response(
            byte[] bodyBytes,
            int statusCode,
            Map<String, List<String>> headers,
            String finalUrl,
            long durationMillis,
            List<RedirectHop> redirectChain
    ) {

        public Response {
            bodyBytes = bodyBytes == null ? new byte[0] : bodyBytes.clone();
            statusCode = statusCode <= 0 ? 200 : statusCode;
            headers = immutableResponseHeaders(headers);
            finalUrl = JsonPayloads.valueOrEmpty(finalUrl).strip();
            durationMillis = Math.max(0L, durationMillis);
            redirectChain = redirectChain == null ? List.of() : List.copyOf(redirectChain);
        }

        /**
         * 构造不含重定向链的标准响应。
         *
         * @param bodyBytes      原始响应字节
         * @param statusCode     HTTP 状态码
         * @param headers        响应头
         * @param finalUrl       最终请求地址
         * @param durationMillis 请求总耗时，单位毫秒
         */
        public Response(
                byte[] bodyBytes,
                int statusCode,
                Map<String, List<String>> headers,
                String finalUrl,
                long durationMillis
        ) {
            this(bodyBytes, statusCode, headers, finalUrl, durationMillis, List.of());
        }

        /**
         * 构造字符串响应，兼容 adapter 单元测试和非 HTTP loader。
         *
         * @param body     响应体
         * @param headers  响应头
         * @param finalUrl 最终请求地址
         */
        public Response(String body, Map<String, List<String>> headers, String finalUrl) {
            this(
                    JsonPayloads.valueOrEmpty(body).getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    200,
                    headers,
                    finalUrl,
                    0L,
                    List.of()
            );
        }

        /**
         * 构造未提供最终请求地址的字符串响应。
         *
         * @param body    响应体
         * @param headers 响应头
         */
        public Response(String body, Map<String, List<String>> headers) {
            this(body, headers, "");
        }

        /**
         * 返回原始响应字节的副本，避免解析器修改共享缓存内容。
         *
         * @return 原始响应字节
         */
        @Override
        public byte[] bodyBytes() {
            return bodyBytes.clone();
        }

        /**
         * 按响应 Content-Type 解码文本。Feed 解析器不应通过该方法读取 XML 字节。
         *
         * @return 解码后的响应文本
         */
        public String body() {
            return HotspotHttpBodyDecoder.decode(bodyBytes, firstHeaderValue("Content-Type"));
        }

        /**
         * 返回本次响应载荷字节数。
         *
         * @return 载荷字节数
         */
        public long payloadBytes() {
            return bodyBytes.length;
        }

        /**
         * 判断来源是否返回 304，304 表示成功但内容未变化。
         *
         * @return 是否未变化
         */
        public boolean notModified() {
            return statusCode == 304;
        }

        /**
         * 返回从原始请求开始连续永久跳转后的稳定地址候选。遇到临时跳转即停止迁移判断。
         *
         * @return 301/308 连续跳转的最后目标；没有永久跳转时返回空字符串
         */
        public String permanentRedirectUrl() {
            String candidate = "";
            for (RedirectHop hop : redirectChain) {
                if (hop == null || (hop.statusCode() != 301 && hop.statusCode() != 308)) {
                    break;
                }
                candidate = hop.toUrl();
            }
            return candidate;
        }

        /**
         * 返回指定响应头的首个值。
         *
         * @param name 响应头名称
         * @return 首个响应头值
         */
        public String firstHeaderValue(String name) {
            List<String> values = headerValues(name);
            return values.isEmpty() ? "" : values.getFirst();
        }

        /**
         * 返回指定响应头的全部值，按大小写不敏感匹配。
         *
         * @param name 响应头名称
         * @return 响应头值列表
         */
        public List<String> headerValues(String name) {
            String targetName = normalizeHeaderName(name);
            if (targetName.isBlank() || headers.isEmpty()) {
                return List.of();
            }
            for (Map.Entry<String, List<String>> entry : headers.entrySet()) {
                if (normalizeHeaderName(entry.getKey()).equals(targetName)) {
                    return entry.getValue();
                }
            }
            return List.of();
        }

        private static Map<String, List<String>> immutableResponseHeaders(Map<String, List<String>> headers) {
            if (headers == null || headers.isEmpty()) {
                return Map.of();
            }
            LinkedHashMap<String, List<String>> result = new LinkedHashMap<>();
            headers.forEach((name, values) -> {
                String cleanName = JsonPayloads.valueOrEmpty(name).strip();
                if (cleanName.isBlank() || values == null || values.isEmpty()) {
                    return;
                }
                ArrayList<String> cleanValues = new ArrayList<>();
                values.forEach(value -> {
                    String cleanValue = JsonPayloads.valueOrEmpty(value).strip();
                    if (!cleanValue.isBlank()) {
                        cleanValues.add(cleanValue);
                    }
                });
                if (!cleanValues.isEmpty()) {
                    result.put(cleanName, Collections.unmodifiableList(cleanValues));
                }
            });
            return result.isEmpty() ? Map.of() : Collections.unmodifiableMap(result);
        }

        private static String normalizeHeaderName(String name) {
            return JsonPayloads.valueOrEmpty(name).strip().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * 单次受控 HTTP 重定向证据。
     *
     * @param statusCode 重定向状态码
     * @param fromUrl    跳转前地址
     * @param toUrl      跳转后地址
     */
    public record RedirectHop(int statusCode, String fromUrl, String toUrl) {

        public RedirectHop {
            fromUrl = JsonPayloads.valueOrEmpty(fromUrl).strip();
            toUrl = JsonPayloads.valueOrEmpty(toUrl).strip();
        }
    }
}
