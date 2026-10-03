package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/** 人工资料证据只读引用，不代表协议执行结果。 */
public record PlatformEvidenceRefDTO(
        @Schema(description = "证据 ID") Long id,
        @Schema(description = "场景键") String sceneKey,
        @Schema(description = "关联规则 ID，可为空") Long ruleBundleId,
        @Schema(description = "登记时规则摘要，可为空") String ruleHash,
        @Schema(description = "证据类型") String sourceType,
        @Schema(description = "资料引用，不自动抓取") String sourceReference,
        @Schema(description = "查阅时间") Instant observedAt,
        @Schema(description = "资料范围与结论") String summary,
        @Schema(description = "未解决冲突") String conflicts,
        @Schema(description = "建议复查时间，可为空") Instant reviewDueAt
) {}
