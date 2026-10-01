package com.pip.studio.module.execution.model.dto;

/**
 * 内容 Owner 的只读来源任务引用，不携带正文、密钥或可伪造执行身份。
 *
 * @param briefId 明确草稿 ID
 * @param briefVersion 原草稿头 CAS 版本
 * @param sourceInputHash 原有序来源与读取器摘要
 * @param readerVersion 原读取器语义版本
 * @param requestId 原操作者范围内的提交幂等键
 */
public record SourceResolutionJobIntentDTO(Long briefId, Long briefVersion, String sourceInputHash,
        String readerVersion, String requestId) {
}
