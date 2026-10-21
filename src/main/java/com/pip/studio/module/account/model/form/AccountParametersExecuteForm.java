package com.pip.studio.module.account.model.form;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

import java.util.Map;

/** 秘密仅本次执行可用，不序列化回前端、不写 Command、Job 或审计。 */
public record AccountParametersExecuteForm(
        @NotNull @Positive @Schema(description = "原空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已确认的参数保存 Command ID") Long commandId,
        @Size(max = 16) @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        @Schema(description = "秘密字段，空或省略保留同一方式的已存值；换方式需重新输入")
        Map<@NotBlank @Size(max = 64) String, @NotNull @Size(max = 4096) String> secretValues) {
    @Override public String toString() {
        return "AccountParametersExecuteForm[workspaceId=" + workspaceId + ", commandId=" + commandId + "]";
    }
}
