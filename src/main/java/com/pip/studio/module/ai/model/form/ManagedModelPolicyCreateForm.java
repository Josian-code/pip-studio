package com.pip.studio.module.ai.model.form;

import com.pip.studio.common.enums.CreationModelRoleEnum;
import com.pip.studio.module.ai.model.dto.ManagedModelSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 新增不可变策略版本；更改模型或规格必须使用新的 policyKey。 */
public record ManagedModelPolicyCreateForm(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_.-]{0,95}")
        @Schema(description = "全局永久策略键，同时作为创建幂等键") String policyKey,
        @NotBlank @Size(max = 128) @Schema(description = "供管理员和用户识别的模型配置名称") String name,
        @NotNull @Schema(description = "strategy/executor/image") CreationModelRoleEnum role,
        @NotNull @Valid @Schema(description = "不含秘密的不可变模型条件") ManagedModelSpecDTO spec) {
}
