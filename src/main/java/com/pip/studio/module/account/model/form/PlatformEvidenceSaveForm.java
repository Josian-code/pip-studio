package com.pip.studio.module.account.model.form;

import com.pip.studio.common.enums.PlatformEvidenceTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.Instant;

/** 人工来源证据仅追加，不允许填写 validationRun 或真实发布回执。 */
public record PlatformEvidenceSaveForm(
        @NotBlank @Schema(description = "对应场景键") String sceneKey,
        @Positive @Schema(description = "对应规则版本，可省略；保存时冻结规则摘要") Long ruleBundleId,
        @NotNull @Schema(description = "人工资料证据种类") PlatformEvidenceTypeEnum sourceType,
        @NotBlank @Size(max = 2048) @Schema(description = "不带查询参数或凭据的官方地址，或源码相对路径") String sourceReference,
        @NotNull @PastOrPresent @Schema(description = "查阅时间，带时区的 ISO-8601") Instant observedAt,
        @NotBlank @Size(max = 2000) @Schema(description = "查阅范围与结论摘要，不存账号秘密或私有内容") String summary,
        @Size(max = 2000) @Schema(description = "尚未解决的冲突，可为空") String conflicts,
        @Schema(description = "建议复查时间，带时区的 ISO-8601；为空表示不设期限") Instant reviewDueAt,
        @NotNull @PositiveOrZero @Schema(description = "已查看场景 CAS") Long expectedSceneVersion,
        @PositiveOrZero @Schema(description = "绑定规则时必填已查看规则 CAS；无规则时为空") Long expectedRuleVersion,
        @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "绑定规则时必填原规则摘要；无规则时为空") String expectedRuleHash,
        @NotBlank @Size(max = 500) @Schema(description = "登记原因，不含秘密或私人内容") String reason
) {
    /** 保持旧调用方的构造契约；未指定期限时由服务端视为无期限证据。 */
    public PlatformEvidenceSaveForm(
            String sceneKey, Long ruleBundleId, PlatformEvidenceTypeEnum sourceType, String sourceReference,
            Instant observedAt, String summary, String conflicts, Long expectedSceneVersion,
            Long expectedRuleVersion, String expectedRuleHash, String reason) {
        this(sceneKey, ruleBundleId, sourceType, sourceReference, observedAt, summary, conflicts, null,
                expectedSceneVersion, expectedRuleVersion, expectedRuleHash, reason);
    }
}
