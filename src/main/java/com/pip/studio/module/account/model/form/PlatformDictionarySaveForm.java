package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 平台动态字典快照维护参数。 */
public record PlatformDictionarySaveForm(
        @NotBlank @Size(max = 64) @Schema(description = "平台标识") String platformKey,
        @Size(max = 128) @Schema(description = "可选场景键") String sceneKey,
        @NotBlank @Size(max = 128) @Schema(description = "字典稳定键") String dictionaryKey,
        @NotBlank @Size(max = 128) @Schema(description = "平台外部字典版本") String externalVersion,
        @NotBlank @Size(max = 64) @Schema(description = "字典来源策略标识") String source,
        @NotBlank @Size(max = 65536) @Schema(description = "受限字典值 JSON") String valuesJson,
        @NotBlank @Pattern(regexp = "active|retired") @Schema(description = "active/retired") String status,
        @Size(max = 64) @Schema(description = "可选失效时间，支持 UTC ISO-8601 或 UTC 本地时间") String expiresAt,
        Long snapshotId,
        Long expectedVersion,
        @NotBlank @Size(max = 500) @Schema(description = "变更原因") String reason
) {
}
