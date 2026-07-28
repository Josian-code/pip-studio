package com.pip.studio.module.content.model.dto;

/**
 * 文章发布执行快照。
 *
 * @param articleId          文章 ID
 * @param workspaceId        所属工作空间 ID
 * @param userId             所属用户 ID
 * @param accountId          所属平台账号 ID
 * @param title              文章标题
 * @param status             文章状态
 * @param sourceType         创作来源类型
 * @param sourcePayloadJson  创作来源负载 JSON
 * @param themeName          排版主题名称
 * @param markdownContent    Markdown 正文
 * @param htmlContent        HTML 正文
 * @param summary            文章摘要
 * @param coverImagePath     封面图片路径
 * @param publishedMediaId   已发布媒体 ID
 */
public record ArticlePublishSnapshotDTO(
        Long articleId,
        Long workspaceId,
        Long userId,
        Long accountId,
        String title,
        String status,
        String sourceType,
        String sourcePayloadJson,
        String themeName,
        String markdownContent,
        String htmlContent,
        String summary,
        String coverImagePath,
        String publishedMediaId
) {
}
