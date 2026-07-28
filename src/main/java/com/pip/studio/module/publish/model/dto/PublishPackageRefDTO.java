package com.pip.studio.module.publish.model.dto;

/**
 * 跨模块使用的发布包引用快照。
 *
 * @param publishPackageId 发布包 ID
 * @param workspaceId      所属工作空间 ID
 * @param contentItemId    内容资产 ID
 * @param platformAccountId 平台账号 ID
 */
public record PublishPackageRefDTO(
        Long publishPackageId,
        Long workspaceId,
        Long contentItemId,
        Long platformAccountId
) {
}
