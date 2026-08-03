package com.pip.studio.module.inspiration.model.dto;

/**
 * 灵感资讯后台批量治理运行策略快照。
 *
 * @param configVersion       来源配置版本
 * @param maxTargets          单次最大目标数
 * @param previewTtlSeconds   影响预览有效期，单位秒
 * @param chunkSize           进度与执行分片大小
 * @param maxConcurrency      单个任务最大并发度
 * @param objectTimeoutSeconds 单对象处理超时，单位秒
 * @param jobTimeoutSeconds   整体任务超时，单位秒
 * @param maxRetries          Job 最大尝试次数
 */
public record InspirationAdminBatchPolicyDTO(
        String configVersion,
        int maxTargets,
        int previewTtlSeconds,
        int chunkSize,
        int maxConcurrency,
        int objectTimeoutSeconds,
        int jobTimeoutSeconds,
        int maxRetries
) {
}
