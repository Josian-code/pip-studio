package com.pip.studio.module.execution.model.dto;

import com.pip.studio.common.enums.CreationModelSourceEnum;
import io.swagger.v3.oas.annotations.media.Schema;

/** 用户自带模型的确认策略；没有平台钱包、价格或额度，供应商费用由用户配置承担。 */
public record WorkspaceCreationPolicyDTO(
        @Schema(description = "确认策略格式版本") int schemaVersion,
        @Schema(description = "必须为 workspace，不允许自动回退托管") CreationModelSourceEnum modelSource,
        @Schema(description = "原冻结输入及工作稿基线请求摘要") String scopeHash) {
    public WorkspaceCreationPolicyDTO {
        if (schemaVersion != 1 || modelSource != CreationModelSourceEnum.WORKSPACE
                || scopeHash == null || !scopeHash.matches("[a-f0-9]{64}")) {
            throw new IllegalArgumentException("自带模型创作确认无效");
        }
    }
}
