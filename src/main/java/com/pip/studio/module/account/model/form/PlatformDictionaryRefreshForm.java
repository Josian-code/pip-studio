package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 平台动态字典手工刷新参数；requestId 用于原请求恢复和幂等。 */
public record PlatformDictionaryRefreshForm(
        @NotBlank @Size(max = 64) @Schema(description = "平台稳定键") String platformKey,
        @Size(max = 128) @Schema(description = "可选场景键") String sceneKey,
        @NotBlank @Size(max = 128) @Schema(description = "字典稳定键") String dictionaryKey,
        @NotBlank @Size(max = 128) @Schema(description = "客户端生成的原请求键") String requestId
) {
}
