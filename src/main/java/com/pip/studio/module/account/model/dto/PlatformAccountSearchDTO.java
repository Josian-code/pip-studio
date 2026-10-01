package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 账号检索条件；由 Service 校验和转义后交给持久化层。 */
public record PlatformAccountSearchDTO(
        @Schema(description = "平台稳定键，空串表示全部平台") String platformKey,
        @Schema(description = "名称或外部身份关键字，使用感叹号转义的 LIKE 模式") String queryPattern,
        @Schema(description = "领域精确值，空串表示不筛选") String domain,
        @Schema(description = "目标受众关键字，使用感叹号转义的 LIKE 模式") String audiencePattern,
        @Schema(description = "已存储连接状态，空串表示不筛选；不等于实时发送资格") String authStatus
) {
}
