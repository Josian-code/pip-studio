package com.pip.studio.module.account.model.form;

import com.pip.studio.module.account.model.dto.PlatformRuleSpecDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 规则草稿维护参数；生命周期状态由服务端控制。 */
public record PlatformRuleSaveForm(
        @NotBlank @Schema(description = "规则所属稳定场景") String sceneKey,
        @Positive @Schema(description = "更新草稿时填写规则 ID；创建新版本时省略") Long ruleBundleId,
        @Schema(description = "更新必填的 CAS 版本") Long expectedVersion,
        @NotNull @Schema(description = "不含账号或凭据的规则规格") PlatformRuleSpecDTO spec,
        @PositiveOrZero @Schema(description = "新建版本时必填已查看场景 CAS，编辑已有草稿时为空") Long expectedSceneVersion,
        @NotBlank @Size(max = 500) @Schema(description = "变更原因，不含秘密或私人内容") String reason
) {}
