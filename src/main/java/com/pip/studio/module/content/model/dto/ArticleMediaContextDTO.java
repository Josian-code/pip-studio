package com.pip.studio.module.content.model.dto;

/**
 * 文章媒体处理上下文快照。
 *
 * @param articleId        文章 ID
 * @param workspaceId      所属工作空间 ID
 * @param userId           所属用户 ID
 * @param accountId        所属平台账号 ID
 * @param title            文章标题
 * @param status           文章状态
 * @param sourceType       创作来源类型
 * @param sourcePayloadJson 创作来源负载 JSON
 * @param themeName        排版主题名称
 * @param styleName        写作风格名称
 * @param markdownContent  Markdown 正文
 * @param htmlContent      HTML 正文
 * @param summary          文章摘要
 * @param qualityJson      质量检测结果 JSON
 * @param coverImagePath   封面图片路径
 * @param publishedMediaId 已发布媒体 ID
 * @param lastTaskId       最近关联任务 ID
 */
public record ArticleMediaContextDTO(
        Long articleId,
        Long workspaceId,
        Long userId,
        Long accountId,
        String title,
        String status,
        String sourceType,
        String sourcePayloadJson,
        String themeName,
        String styleName,
        String markdownContent,
        String htmlContent,
        String summary,
        String qualityJson,
        String coverImagePath,
        String publishedMediaId,
        Long lastTaskId
) {
}
