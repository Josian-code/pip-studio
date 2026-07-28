package com.pip.studio.module.ai.model.dto;

/**
 * 模型运行配置快照。
 *
 * @param id        配置 ID
 * @param name      配置名称
 * @param provider  模型供应商
 * @param baseUrl   API Base URL
 * @param model     模型名称
 * @param apiKey    API Key
 * @param apiSecret API Secret
 */
public record ModelProfileSnapshot(
        String id,
        String name,
        String provider,
        String baseUrl,
        String model,
        String apiKey,
        String apiSecret
) {

    public ModelProfileSnapshot {
        id = text(id);
        name = text(name);
        provider = text(provider);
        baseUrl = text(baseUrl);
        model = text(model);
        apiKey = text(apiKey);
        apiSecret = text(apiSecret);
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }
}
