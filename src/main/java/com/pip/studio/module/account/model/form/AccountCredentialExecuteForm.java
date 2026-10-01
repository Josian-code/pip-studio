package com.pip.studio.module.account.model.form;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

/** 秘密仅在明确确认后的执行请求中使用，不序列化、不写任务或审计。 */
public record AccountCredentialExecuteForm(
        @NotNull @Positive @Schema(description = "原始空间 ID") Long workspaceId,
        @NotNull @Positive @Schema(description = "已明确确认的凭据配置 Command ID") Long commandId,
        @NotBlank @Size(max = 4096) @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
        @Schema(description = "本次输入的 Secret，最多 4096 字符，仅写入，不回显") String secret) {
    @Override
    public String toString() {
        return "AccountCredentialExecuteForm[workspaceId=" + workspaceId + ", commandId=" + commandId + "]";
    }
}
