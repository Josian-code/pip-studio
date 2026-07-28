package com.pip.studio.module.content.model.dto;

/**
 * 跨模块使用的文章工作区删除结果。
 *
 * @param success      是否删除成功
 * @param message      删除结果提示
 * @param deletedCount 删除数量
 */
public record ArticleWorkspaceDeleteResultDTO(boolean success, String message, int deletedCount) {
}
