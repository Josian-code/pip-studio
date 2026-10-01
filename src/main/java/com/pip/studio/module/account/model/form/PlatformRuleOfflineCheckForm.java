package com.pip.studio.module.account.model.form;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 无外部副作用的规则样例检查，不改变规则生命周期。 */
public record PlatformRuleOfflineCheckForm(
        @NotBlank @Schema(description = "已读取的稳定场景键") String sceneKey,
        @NotNull @Positive @Schema(description = "明确的规则版本 ID") Long ruleBundleId,
        @NotNull @PositiveOrZero @Schema(description = "已读取的场景 CAS") Long expectedSceneVersion,
        @NotNull @PositiveOrZero @Schema(description = "已读取的规则 CAS") Long expectedRuleVersion,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "已读取的规范规则 SHA-256")
        String expectedRuleHash,
        @NotNull @Size(min = 2, max = 8) @Valid
        @Schema(description = "2 至 8 个合成字段样例，至少一个预期通过和一个预期拒绝")
        List<Sample> samples
) {
    /** 样例字段仅在内存中校验，不返回原文、入库或调用第三方。 */
    public record Sample(
            @NotBlank @Size(max = 40) @Schema(description = "样例名称，不含私人内容") String name,
            @NotNull @Schema(description = "合成的平台字段 JSON 对象，不含账号、凭据或私人内容") JsonNode fields,
            @NotNull @Schema(description = "预期是否被当前字段 Schema 接受") Boolean expectedAccepted,
            @Schema(description = "可选合成图片元数据清单；不含 assetId、引用或真实文件") JsonNode mediaManifest,
            @Schema(description = "提供媒体样例时必须说明预期是否符合角色、数量与规格") Boolean expectedMediaAccepted
    ) {
        /** 保留既有字段样例请求的构造语义；媒体未提供即未检查。 */
        public Sample(String name, JsonNode fields, Boolean expectedAccepted) {
            this(name, fields, expectedAccepted, null, null);
        }
    }
}
