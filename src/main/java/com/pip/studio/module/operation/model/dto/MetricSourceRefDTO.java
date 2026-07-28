package com.pip.studio.module.operation.model.dto;

/**
 * 跨模块使用的指标来源引用快照。
 *
 * @param metricSourceId   指标来源 ID
 * @param workspaceId      所属工作空间 ID
 * @param contentItemId    内容资产 ID
 * @param topicIdeaId      选题 ID
 * @param publishPackageId 发布包 ID
 * @param publishAttemptId 发布尝试 ID
 */
public record MetricSourceRefDTO(
        Long metricSourceId,
        Long workspaceId,
        Long contentItemId,
        Long topicIdeaId,
        Long publishPackageId,
        Long publishAttemptId
) {
}
