package com.pip.studio.module.publish.model.dto;

/**
 * 跨模块使用的发布尝试引用快照。
 *
 * @param publishAttemptId 发布尝试 ID
 * @param workspaceId      所属工作空间 ID
 * @param publishPackageId 发布包 ID
 * @param status           尝试状态
 * @param actionType       动作类型
 * @param externalRefId    外部引用 ID
 * @param traceId          追踪 ID
 */
public record PublishAttemptRefDTO(
        Long publishAttemptId,
        Long workspaceId,
        Long publishPackageId,
        String status,
        String actionType,
        String externalRefId,
        String traceId
) {
}
