package com.pip.studio.module.ai.service;

import com.pip.studio.module.external.ai.config.AiProviderEndpointCatalog;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 模型供应商业务目录，集中维护默认模型和模型供应商选择规则。
 */
public final class ModelProviderCatalogService {

    /**
     * 默认 OpenAI 兼容 Base URL。
     */
    public static final String DEFAULT_OPENAI_BASE_URL = AiProviderEndpointCatalog.DEFAULT_OPENAI_BASE_URL;
    /**
     * 默认文本模型名称。
     */
    public static final String DEFAULT_TEXT_MODEL = "gpt-4.1-mini";
    /**
     * 默认图片模型名称。
     */
    public static final String DEFAULT_IMAGE_MODEL = "gpt-image-1";

    private static final Map<String, String> IMAGE_PROVIDER_DEFAULT_MODELS = Map.of(
            "openai", DEFAULT_IMAGE_MODEL,
            "doubao", "doubao-seedream-5-0-260128",
            "gemini", "gemini-3.1-flash-image-preview",
            "dashscope", "qwen-image-2.0-pro",
            "minimax", "image-01",
            "replicate", "google/nano-banana-pro",
            "azure_openai", "dall-e-3",
            "openrouter", "google/gemini-3.1-flash-image-preview",
            "jimeng", "jimeng_t2i_v40"
    );
    private ModelProviderCatalogService() {
    }

    /**
     * 将文本模型协议别名归一为 openai 或 anthropic。
     *
     * @param value    原始协议值
     * @param fallback 默认协议
     * @return 归一化后的协议
     */
    public static String normalizeProtocol(String value, String fallback) {
        String normalized = text(value).toLowerCase(Locale.ROOT).replace("_", "-");
        if (Set.of("openai", "openai-compatible", "openai-compatible-api", "openai-api").contains(normalized)) {
            return "openai";
        }
        if (Set.of("anthropic", "claude").contains(normalized)) {
            return "anthropic";
        }
        return Set.of("openai", "anthropic").contains(fallback) ? fallback : "openai";
    }

    /**
     * 根据文本模型协议返回默认 Base URL。
     *
     * @param protocol 文本模型协议
     * @return 默认 Base URL
     */
    public static String defaultBaseUrlForProtocol(String protocol) {
        return AiProviderEndpointCatalog.defaultTextBaseUrl(normalizeProtocol(protocol, "openai"));
    }

    /**
     * 从配置值、模型名和 Base URL 解析实际文本协议。
     *
     * @param value    显式协议或供应商
     * @param baseUrl  模型 Base URL
     * @param model    模型名称
     * @param fallback 默认协议
     * @return openai 或 anthropic
     */
    public static String resolveTextProtocol(String value, String baseUrl, String model, String fallback) {
        String protocol = normalizeProtocol(value, fallback);
        String normalizedModel = ModelProfilePayloads.normalizeTextModelName(model).toLowerCase(Locale.ROOT);
        String normalizedBaseUrl = text(baseUrl).toLowerCase(Locale.ROOT);
        if ("anthropic".equals(protocol)
                && (normalizedModel.startsWith("gpt-")
                || (!normalizedBaseUrl.contains("anthropic") && !normalizedModel.contains("claude")))) {
            return "openai";
        }
        if ("openai".equals(protocol)
                && (normalizedModel.startsWith("claude") || normalizedBaseUrl.contains("anthropic"))) {
            return "anthropic";
        }
        return protocol;
    }

    /**
     * 将图片模型协议别名归一为可用图片服务商。
     *
     * @param value    原始协议
     * @param fallback 默认协议
     * @return 归一化后的图片协议
     */
    public static String normalizeImageProvider(String value, String fallback) {
        String text = text(value).toLowerCase(Locale.ROOT).replace("_", "-");
        if (Set.of("doubao", "volcengine", "ark", "doubao-seedream").contains(text)) {
            return "doubao";
        }
        if (Set.of("gemini", "google", "google-gemini", "imagen").contains(text)) {
            return "gemini";
        }
        if (Set.of("dashscope", "aliyun", "tongyi", "qwen-image").contains(text)) {
            return "dashscope";
        }
        if (Set.of("minimax", "mini-max").contains(text)) {
            return "minimax";
        }
        if ("replicate".equals(text)) {
            return "replicate";
        }
        if (Set.of("azure-openai", "azure").contains(text)) {
            return "azure_openai";
        }
        if ("openrouter".equals(text)) {
            return "openrouter";
        }
        if (Set.of("jimeng", "jimeng-ai", "bytedance-jimeng").contains(text)) {
            return "jimeng";
        }
        if (Set.of("openai", "openai-compatible", "openai-compatible-api", "openai-api").contains(text)) {
            return "openai";
        }
        return IMAGE_PROVIDER_DEFAULT_MODELS.containsKey(fallback) ? fallback : "openai";
    }

    /**
     * 从显式值、Base URL 和模型名推断图片模型协议。
     *
     * @param value    显式协议
     * @param baseUrl  图片模型 Base URL
     * @param model    图片模型名称
     * @param fallback 默认协议
     * @return 解析后的图片模型协议
     */
    public static String resolveImageProvider(String value, String baseUrl, String model, String fallback) {
        String explicitProvider = text(value);
        if (!explicitProvider.isBlank()) {
            return normalizeImageProvider(explicitProvider, fallback);
        }
        String modelText = text(model).toLowerCase(Locale.ROOT);
        if (modelText.startsWith("doubao-seedream") || modelText.contains("seedream")) {
            return "doubao";
        }
        if (modelText.startsWith("gemini") || modelText.contains("imagen")) {
            return "gemini";
        }
        if (modelText.startsWith("qwen-image")) {
            return "dashscope";
        }
        if (modelText.startsWith("image-01") || modelText.startsWith("minimax")) {
            return "minimax";
        }
        if (modelText.startsWith("jimeng")) {
            return "jimeng";
        }
        if (modelText.startsWith("gpt-image-") || modelText.startsWith("dall-e")) {
            return "openai";
        }
        String endpointProvider = AiProviderEndpointCatalog.detectImageProvider(baseUrl);
        if (!endpointProvider.isBlank()) {
            return endpointProvider;
        }
        return normalizeImageProvider(value, fallback);
    }

    /**
     * 根据图片模型协议返回默认 Base URL。
     *
     * @param provider 图片模型协议
     * @return 默认 Base URL
     */
    public static String defaultImageBaseUrlForProvider(String provider) {
        String normalized = normalizeImageProvider(provider, "openai");
        return AiProviderEndpointCatalog.defaultImageBaseUrl(normalized);
    }

    /**
     * 根据图片模型协议返回默认模型名。
     *
     * @param provider 图片模型协议
     * @return 默认模型名
     */
    public static String defaultImageModelForProvider(String provider) {
        String normalized = normalizeImageProvider(provider, "openai");
        return IMAGE_PROVIDER_DEFAULT_MODELS.getOrDefault(normalized, DEFAULT_IMAGE_MODEL);
    }

    private static String text(Object value) {
        return value == null ? "" : String.valueOf(value).trim();
    }

}
