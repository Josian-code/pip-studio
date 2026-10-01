package com.pip.studio.module.ai.model.dto;

/**
 * 显式 Workspace 的现有模型配置条件，不是云端默认、预算或在线健康证明。
 *
 * @param executorText 当前执笔文本配置，可空
 * @param strategyText 当前策略文本配置，可空
 * @param image 当前图片配置，可空
 */
public record ModelGenerationReadinessDTO(ModelConfigurationReadinessDTO executorText,
        ModelConfigurationReadinessDTO strategyText, ModelConfigurationReadinessDTO image) {
}
