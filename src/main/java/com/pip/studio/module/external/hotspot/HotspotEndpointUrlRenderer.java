package com.pip.studio.module.external.hotspot;

import com.fasterxml.jackson.databind.JsonNode;
import com.pip.studio.common.util.JsonPayloads;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 配置化热点渠道 URL 渲染策略。
 */
final class HotspotEndpointUrlRenderer {

    // 未显式指定时区的国内渠道日期变量默认使用中国时区。
    private static final ZoneId CHINA_ZONE_ID = ZoneId.of("Asia/Shanghai");
    // 采集地址运行时占位符匹配规则。
    private static final Pattern RUNTIME_PLACEHOLDER_PATTERN = Pattern.compile("\\{([^{}]+)}");

    private HotspotEndpointUrlRenderer() {
    }

    /**
     * 渲染 endpoint URL，占位符和 queryParams 都在这里统一处理。
     *
     * @param endpointUrl endpoint 模板
     * @param config      rawConfigJson
     * @param nowMillis   当前毫秒时间戳
     * @return 渲染后的 URL
     */
    public static String renderEndpointUrl(String endpointUrl, JsonNode config, long nowMillis) {
        return renderEndpointUrl(endpointUrl, config, nowMillis, null);
    }

    /**
     * 渲染 endpoint URL，占位符、运行时变量和 queryParams 都在这里统一处理。
     *
     * @param endpointUrl endpoint 模板
     * @param config      rawConfigJson
     * @param nowMillis   当前毫秒时间戳
     * @param context     运行时上下文
     * @return 渲染后的 URL
     */
    public static String renderEndpointUrl(
            String endpointUrl,
            JsonNode config,
            long nowMillis,
            HotspotRuntimeContext context
    ) {
        String renderedUrl = renderRuntimeText(endpointUrl, nowMillis, context).strip();
        return appendQueryParams(renderedUrl, queryParams(config, nowMillis, context));
    }

    /**
     * 渲染时间和运行时占位符。
     *
     * @param value     原始文本
     * @param nowMillis 当前毫秒时间戳
     * @param context   运行时上下文
     * @return 渲染后的文本
     */
    public static String renderRuntimeText(String value, long nowMillis, HotspotRuntimeContext context) {
        String text = renderTimePlaceholders(value, nowMillis);
        if (context == null || text.isBlank()) {
            return text;
        }
        Matcher matcher = RUNTIME_PLACEHOLDER_PATTERN.matcher(text);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String placeholder = matcher.group(1);
            String replacement = resolveRuntimePlaceholder(placeholder, context);
            matcher.appendReplacement(
                    result,
                    Matcher.quoteReplacement(replacement == null ? matcher.group() : replacement)
            );
        }
        matcher.appendTail(result);
        return result.toString();
    }

    /**
     * 渲染时间占位符。
     *
     * @param value     原始文本
     * @param nowMillis 当前毫秒时间戳
     * @return 渲染后的文本
     */
    public static String renderTimePlaceholders(String value, long nowMillis) {
        LocalDate today = LocalDate.ofInstant(Instant.ofEpochMilli(nowMillis), CHINA_ZONE_ID);
        String todayYmd = today.format(DateTimeFormatter.BASIC_ISO_DATE);
        String todayMonth2 = today.format(DateTimeFormatter.ofPattern("MM"));
        String todayDay2 = today.format(DateTimeFormatter.ofPattern("dd"));
        String todayMonthDay4 = today.format(DateTimeFormatter.ofPattern("MMdd"));
        return JsonPayloads.valueOrEmpty(value)
                .replace("{todayYmd}", todayYmd)
                .replace("{todayMonth2}", todayMonth2)
                .replace("{todayDay2}", todayDay2)
                .replace("{todayMonthDay4}", todayMonthDay4)
                .replace("{nowMillis}", String.valueOf(nowMillis))
                .replace("{nowSeconds}", String.valueOf(nowMillis / 1000));
    }

    /**
     * 解析并渲染配置化 queryParams。
     *
     * @param config    rawConfigJson
     * @param nowMillis 当前毫秒时间戳
     * @return query 参数
     */
    public static Map<String, String> queryParams(JsonNode config, long nowMillis) {
        return queryParams(config, nowMillis, null);
    }

    /**
     * 解析并渲染配置化 queryParams，支持运行时上下文占位符。
     *
     * @param config    rawConfigJson
     * @param nowMillis 当前毫秒时间戳
     * @param context   运行时上下文
     * @return query 参数
     */
    public static Map<String, String> queryParams(JsonNode config, long nowMillis, HotspotRuntimeContext context) {
        return HotspotConfiguredPayloadReader.renderedStringMapField(config, nowMillis, context, "queryParams", "query_params");
    }

    /**
     * 追加 query 参数，保留原 URL 的 fragment。
     *
     * @param endpointUrl            endpoint
     * @param configuredQueryParams  配置化 query 参数
     * @return 追加后的 URL
     */
    public static String appendQueryParams(String endpointUrl, Map<String, String> configuredQueryParams) {
        String text = JsonPayloads.valueOrEmpty(endpointUrl).strip();
        if (text.isBlank() || configuredQueryParams == null || configuredQueryParams.isEmpty()) {
            return text;
        }
        UrlParts parts = splitUrlParts(text);
        String separator = parts.rawQuery().isBlank() ? "?" : "&";
        return parts.baseUrl()
                + (parts.rawQuery().isBlank() ? "" : "?" + parts.rawQuery())
                + separator
                + queryString(configuredQueryParams)
                + parts.fragment();
    }

    /**
     * URL query 编码。
     *
     * @param params query 参数
     * @return 编码后 query string
     */
    public static String queryString(Map<String, String> params) {
        StringBuilder result = new StringBuilder();
        if (params == null) {
            return "";
        }
        params.forEach((key, value) -> {
            if (!result.isEmpty()) {
                result.append('&');
            }
            result.append(URLEncoder.encode(JsonPayloads.valueOrEmpty(key), StandardCharsets.UTF_8))
                    .append('=')
                    .append(URLEncoder.encode(JsonPayloads.valueOrEmpty(value), StandardCharsets.UTF_8));
        });
        return result.toString();
    }

    /**
     * 拆分 URL 的基础地址、原始 query 和 fragment。
     *
     * @param url URL
     * @return URL 拆分结果
     */
    public static UrlParts splitUrlParts(String url) {
        String text = JsonPayloads.valueOrEmpty(url).strip();
        int fragmentIndex = text.indexOf('#');
        String fragment = fragmentIndex < 0 ? "" : text.substring(fragmentIndex);
        String withoutFragment = fragmentIndex < 0 ? text : text.substring(0, fragmentIndex);
        int queryIndex = withoutFragment.indexOf('?');
        if (queryIndex < 0) {
            return new UrlParts(withoutFragment, "", fragment, Map.of());
        }
        String baseUrl = withoutFragment.substring(0, queryIndex);
        String rawQuery = withoutFragment.substring(queryIndex + 1);
        return new UrlParts(baseUrl, rawQuery, fragment, parseQueryParams(rawQuery));
    }

    private static Map<String, String> parseQueryParams(String rawQuery) {
        if (JsonPayloads.valueOrEmpty(rawQuery).isBlank()) {
            return Map.of();
        }
        LinkedHashMap<String, String> result = new LinkedHashMap<>();
        for (String part : rawQuery.split("&")) {
            if (part.isBlank()) {
                continue;
            }
            int index = part.indexOf('=');
            String key = index < 0 ? part : part.substring(0, index);
            String value = index < 0 ? "" : part.substring(index + 1);
            result.put(URLDecoder.decode(key, StandardCharsets.UTF_8), URLDecoder.decode(value, StandardCharsets.UTF_8));
        }
        return result;
    }

    /**
     * URL 拆分结果。
     *
     * @param baseUrl     不含 query 和 fragment 的 URL
     * @param rawQuery    原始 query
     * @param fragment    fragment
     * @param queryParams 解码后的 query 参数
     */
    public record UrlParts(String baseUrl, String rawQuery, String fragment, Map<String, String> queryParams) {
    }

    /**
     * 配置化热点采集的单次运行时上下文，保存 HTTP sequence 捕获值、临时 Cookie 和分页变量。
     */
    public static final class HotspotRuntimeContext {

        private final LinkedHashMap<String, String> captures;
        private final LinkedHashMap<String, String> cookies;
        private final LinkedHashMap<String, String> variables;

        private HotspotRuntimeContext(
                Map<String, String> captures,
                Map<String, String> cookies,
                Map<String, String> variables
        ) {
            this.captures = new LinkedHashMap<>(captures == null ? Map.of() : captures);
            this.cookies = new LinkedHashMap<>(cookies == null ? Map.of() : cookies);
            this.variables = new LinkedHashMap<>(variables == null ? Map.of() : variables);
        }

        /**
         * 创建空运行时上下文。
         *
         * @return 空上下文
         */
        public static HotspotRuntimeContext empty() {
            return new HotspotRuntimeContext(Map.of(), Map.of(), Map.of());
        }

        /**
         * 复制当前上下文并追加普通运行时变量。
         *
         * @param name  变量名
         * @param value 变量值
         * @return 新上下文
         */
        public HotspotRuntimeContext withVariable(String name, String value) {
            LinkedHashMap<String, String> nextVariables = new LinkedHashMap<>(variables);
            putIfPresent(nextVariables, name, value);
            return new HotspotRuntimeContext(captures, cookies, nextVariables);
        }

        /**
         * 运行时请求头。当前只把 sequence 派生 Cookie 作为运行时 Header 透传。
         *
         * @return Header Map
         */
        public Map<String, String> runtimeHeaders() {
            String cookieHeader = cookieHeader();
            return cookieHeader.isBlank() ? Map.of() : Map.of("Cookie", cookieHeader);
        }

        void putCapture(String name, String value) {
            putIfPresent(captures, name, value);
        }

        void putCookie(String name, String value) {
            putIfPresent(cookies, name, value);
        }

        String resolve(String namespace, String name) {
            String cleanNamespace = clean(namespace);
            String cleanName = clean(name);
            if (cleanName.isBlank()) {
                return null;
            }
            if ("capture".equalsIgnoreCase(cleanNamespace)) {
                return captures.get(cleanName);
            }
            if ("cookie".equalsIgnoreCase(cleanNamespace)) {
                return cookies.get(cleanName);
            }
            if ("var".equalsIgnoreCase(cleanNamespace) || "variable".equalsIgnoreCase(cleanNamespace)) {
                return variables.get(cleanName);
            }
            return null;
        }

        String resolveBare(String name) {
            String cleanName = clean(name);
            if (cleanName.isBlank()) {
                return null;
            }
            String value = variables.get(cleanName);
            if (value != null) {
                return value;
            }
            return captures.get(cleanName);
        }

        private String cookieHeader() {
            if (cookies.isEmpty()) {
                return "";
            }
            StringBuilder result = new StringBuilder();
            cookies.forEach((name, value) -> {
                if (!result.isEmpty()) {
                    result.append("; ");
                }
                result.append(name).append('=').append(value);
            });
            return result.toString();
        }
    }

    private static String resolveRuntimePlaceholder(String placeholder, HotspotRuntimeContext context) {
        String cleanPlaceholder = JsonPayloads.valueOrEmpty(placeholder).strip();
        if (cleanPlaceholder.isBlank()) {
            return "";
        }
        int transformIndex = cleanPlaceholder.indexOf(':');
        String transform = transformIndex < 0 ? "" : cleanPlaceholder.substring(0, transformIndex).strip();
        String key = transformIndex < 0 ? cleanPlaceholder : cleanPlaceholder.substring(transformIndex + 1).strip();
        String value = resolveRuntimeKey(key, context);
        if (value == null) {
            return null;
        }
        if ("urlEncode".equalsIgnoreCase(transform) || "url_encode".equalsIgnoreCase(transform)) {
            return URLEncoder.encode(value, StandardCharsets.UTF_8);
        }
        return value;
    }

    private static String resolveRuntimeKey(String key, HotspotRuntimeContext context) {
        String cleanKey = JsonPayloads.valueOrEmpty(key).strip();
        int dotIndex = cleanKey.indexOf('.');
        if (dotIndex > 0) {
            return context.resolve(cleanKey.substring(0, dotIndex), cleanKey.substring(dotIndex + 1));
        }
        return context.resolveBare(cleanKey);
    }

    private static void putIfPresent(Map<String, String> target, String name, String value) {
        String cleanName = clean(name);
        String cleanValue = clean(value);
        if (!cleanName.isBlank() && !cleanValue.isBlank()) {
            target.put(cleanName, cleanValue);
        }
    }

    private static String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).strip();
    }
}
