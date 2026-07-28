package com.pip.studio.module.content.model.dto;

/**
 * 运营上下文快照使用的内容摘要。
 *
 * @param contentItemId 内容资产 ID
 * @param contentType   内容类型
 * @param title         内容标题
 * @param summary       内容摘要
 * @param status        内容状态
 */
public record OperatingBriefContentSummaryDTO(
        Long contentItemId,
        String contentType,
        String title,
        String summary,
        String status
) {
}
