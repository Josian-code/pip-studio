package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 只导出明确选中的有限版本；CAS/hash 防止检查后草稿已变却静默导出。 */
public record PlatformConfigExportForm(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{0,63}")
        @Schema(description = "一个真实发布平台") String platformKey,
        @NotNull @PositiveOrZero @Schema(description = "平台 CAS") Long expectedPlatformVersion,
        @NotNull @Size(min = 1, max = 16) @Valid
        @Schema(description = "1 至 16 个场景的明确规则，不自动查最新或全量版本") List<@NotNull Selection> rules
) {
    /** 每个场景最多一份版本和十六个明确资料引用。 */
    public record Selection(
            @NotNull @Positive @Schema(description = "规则版本 ID") Long ruleBundleId,
            @NotNull @PositiveOrZero @Schema(description = "场景 CAS") Long expectedSceneVersion,
            @NotNull @PositiveOrZero @Schema(description = "规则行 CAS") Long expectedRuleVersion,
            @NotBlank @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "已查看的规则 SHA-256") String ruleHash,
            @NotNull @Size(max = 16)
            @Schema(description = "明确选中的公开证据 ID；不导出摘要、冲突、时间或操作者")
            List<@NotNull @Positive Long> evidenceIds
    ) {}
}
