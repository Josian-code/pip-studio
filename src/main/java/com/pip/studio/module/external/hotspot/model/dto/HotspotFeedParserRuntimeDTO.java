package com.pip.studio.module.external.hotspot.model.dto;

/**
 * Feedparser Worker 运行配置快照。
 *
 * @param enabled                        是否启用
 * @param available                      当前配置是否允许调用
 * @param configurationStatus            配置状态
 * @param baseUrlConfigured              是否配置服务地址
 * @param maxConcurrentRequests          单实例最大并发
 * @param acquireTimeoutMillis           等待并发许可超时毫秒
 * @param responseTimeoutMillis          单次解析超时毫秒
 * @param dailyRequestBudget             单实例每日调用预算
 * @param legacyEmergencyFallbackEnabled 是否允许旧 DOM 最后应急
 */
public record HotspotFeedParserRuntimeDTO(
        boolean enabled,
        boolean available,
        String configurationStatus,
        boolean baseUrlConfigured,
        int maxConcurrentRequests,
        int acquireTimeoutMillis,
        int responseTimeoutMillis,
        int dailyRequestBudget,
        boolean legacyEmergencyFallbackEnabled
) {
}
