package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 平台规则的跨模块只读引用；不传递持久化实体。 */
public record PlatformSceneRuleRefDTO(
        @Schema(description = "规则 ID") Long ruleBundleId,
        @Schema(description = "所属场景") String sceneKey,
        @Schema(description = "业务版本号") int versionNo,
        @Schema(description = "CAS 版本") Long version,
        @Schema(description = "规则状态") String status,
        @Schema(description = "规范化 SHA-256 摘要") String ruleHash,
        @Schema(description = "规则规格") PlatformRuleSpecDTO spec
) {}
