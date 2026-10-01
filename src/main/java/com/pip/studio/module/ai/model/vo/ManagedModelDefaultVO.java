package com.pip.studio.module.ai.model.vo;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import io.swagger.v3.oas.annotations.media.Schema;

/** 默认策略查询结果；无默认是明确状态，不从分页列表推断或选择其他策略。 */
public record ManagedModelDefaultVO(
        @Schema(description = "查询的模型角色：strategy/executor/image") CreationModelRoleEnum role,
        @Schema(description = "当前默认策略；未设置时为空，停用默认仍返回原策略") ManagedModelPolicyVO policy) {
}
