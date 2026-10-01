package com.pip.studio.module.account.model.form;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.PlatformDeliveryActionEnum;
import com.pip.studio.common.enums.PlatformDeliveryModeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 场景身份维护参数，不允许从此入口激活规则。 */
public record PlatformSceneSaveForm(
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_]{1,63}")
        @Schema(description = "发布平台标识") String platformKey,
        @NotBlank @Pattern(regexp = "[a-z][a-z0-9_.-]{1,127}")
        @Schema(description = "全局稳定 sceneKey，以 platformKey 加点开头") String sceneKey,
        @NotBlank @Size(max = 128) @Schema(description = "场景名称") String name,
        @NotNull @Schema(description = "成品形式") CreationContentTypeEnum contentType,
        @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_.-]{0,63}")
        @Schema(description = "表现子型，可省略") String presentationSubtype,
        @NotNull @Schema(description = "交付通道") PlatformDeliveryModeEnum deliveryMode,
        @NotNull @Schema(description = "交付动作，必须与通道一致") PlatformDeliveryActionEnum deliveryAction,
        @Schema(description = "更新必填，新建为空") Long expectedVersion,
        @NotBlank @Size(max = 500) @Schema(description = "变更原因，不含秘密或私人内容") String reason
) {}
