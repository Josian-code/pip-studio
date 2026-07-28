package com.pip.studio.module.external.ai.config;

import java.util.Locale;
import java.util.Map;

/**
 * AI 第三方供应商 endpoint 目录，集中隔离供应商地址和域名识别规则。
 */
public final class AiProviderEndpointCatalog {

    public static final String DEFAULT_OPENAI_BASE_URL = "https://api.openai.com/v1";
    public static final String DEFAULT_ANTHROPIC_BASE_URL = "https://api.anthropic.com/v1";

    private static final Map<String, String> IMAGE_PROVIDER_BASE_URLS = Map.of(
            "openai", DEFAULT_OPENAI_BASE_URL,
            "doubao", "https://ark.cn-beijing.volces.com/api/v3",
            "gemini", "https://generativelanguage.googleapis.com/v1beta",
            "dashscope", "https://dashscope.aliyuncs.com/api/v1",
            "minimax", "https://api.minimax.io/v1",
            "replicate", "https://api.replicate.com/v1",
            "azure_openai", "",
            "openrouter", "https://openrouter.ai/api/v1",
            "jimeng", "https://visual.volcengineapi.com"
    );

    private AiProviderEndpointCatalog() {
    }

    public static String defaultTextBaseUrl(String protocol) {
        return "anthropic".equals(normalize(protocol))
                ? DEFAULT_ANTHROPIC_BASE_URL
                : DEFAULT_OPENAI_BASE_URL;
    }

    public static String defaultImageBaseUrl(String provider) {
        return IMAGE_PROVIDER_BASE_URLS.getOrDefault(normalize(provider), DEFAULT_OPENAI_BASE_URL);
    }

    public static String detectImageProvider(String baseUrl) {
        String url = normalize(baseUrl);
        if (url.contains("ark.cn-beijing.volces.com") || url.contains("volces.com")) {
            return "doubao";
        }
        if (url.contains("generativelanguage.googleapis.com")) {
            return "gemini";
        }
        if (url.contains("dashscope.aliyuncs.com")) {
            return "dashscope";
        }
        if (url.contains("api.minimax.io")) {
            return "minimax";
        }
        if (url.contains("api.replicate.com")) {
            return "replicate";
        }
        if (url.contains("openai.azure.com")) {
            return "azure_openai";
        }
        if (url.contains("openrouter.ai")) {
            return "openrouter";
        }
        if (url.contains("visual.volcengineapi.com")) {
            return "jimeng";
        }
        if (url.contains("api.openai.com") || url.contains("localhost:8317") || url.contains("127.0.0.1:8317")) {
            return "openai";
        }
        return "";
    }

    private static String normalize(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }
}
