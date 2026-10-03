package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 已启用平台应用的无秘密运行时摘要；不包含 Secret、Token 或凭据正文。 */
@Schema(description = "平台应用运行时摘要")
public record PlatformApplicationRuntimeDTO(
        @Schema(description = "平台稳定键") String platformKey,
        @Schema(description = "应用稳定键") String applicationKey,
        @Schema(description = "授权方式") String authType,
        @Schema(description = "应用配置摘要") String applicationHash
) {}
