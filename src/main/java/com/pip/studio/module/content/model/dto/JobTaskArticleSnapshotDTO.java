package com.pip.studio.module.content.model.dto;

import java.util.List;

/**
 * Job 任务中心展示用的文章快照。
 *
 * @param articleId               文章 ID
 * @param ownerUserId             文章归属用户 ID
 * @param title                   标题
 * @param markdownContent         Markdown 正文
 * @param htmlContent             HTML 正文
 * @param sourcePayloadJson       来源 payload JSON
 * @param qualityJson             质量检测 JSON
 * @param workspaceRow            工作区列表展示行
 * @param qualityHumanizerLabels  去 AI 味标签
 */
public record JobTaskArticleSnapshotDTO(
        Long articleId,
        Long ownerUserId,
        String title,
        String markdownContent,
        String htmlContent,
        String sourcePayloadJson,
        String qualityJson,
        ArticleWorkspaceRowDTO workspaceRow,
        List<String> qualityHumanizerLabels
) {
}
