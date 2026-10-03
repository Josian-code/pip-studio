package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformEvidenceRefDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;

/** 人工资料证据 HTTP 响应，不代表真实联调。 */
public record PlatformEvidenceVO(
        @Schema(description = "证据 ID，十进制字符串") String id,
        @Schema(description = "稳定场景键") String sceneKey,
        @Schema(description = "对应规则 ID，可为空") String ruleBundleId,
        @Schema(description = "登记时规则摘要") String ruleHash,
        @Schema(description = "证据种类") String sourceType,
        @Schema(description = "资料来源地址或代码路径") String sourceReference,
        @Schema(description = "查阅时间，ISO-8601") Instant observedAt,
        @Schema(description = "实际查阅范围与结论") String summary,
        @Schema(description = "未解决冲突") String conflicts,
        @Schema(description = "建议复查时间，可为空") Instant reviewDueAt
) {
    /** 转换资料证据，时间保持有时区语义。 */
    public static PlatformEvidenceVO from(PlatformEvidenceRefDTO ref) {
        return new PlatformEvidenceVO(String.valueOf(ref.id()), ref.sceneKey(),
                ref.ruleBundleId() == null ? null : ref.ruleBundleId().toString(), ref.ruleHash(),
                ref.sourceType(), ref.sourceReference(), ref.observedAt(), ref.summary(), ref.conflicts(),
                ref.reviewDueAt());
    }
}
