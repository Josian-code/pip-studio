package com.pip.studio.module.content.model.dto;

/**
 * 跨模块使用的文章工作区文章引用。
 *
 * @param articleId 文章 ID
 * @param userId    所属用户 ID
 * @param accountId 所属平台账号 ID
 * @param status    文章状态
 */
public record ArticleWorkspaceArticleRefDTO(Long articleId, Long userId, Long accountId, String status) {
}
