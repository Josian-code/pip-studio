package com.pip.studio.module.account.model.form;

import com.pip.studio.common.enums.SocialPlatformCatalogStageEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** 独立维护平台目录阶段和三个能力开关，不改变场景规则生效指针。 */
public record PlatformCapabilityControlForm(
        @NotBlank @Schema(description = "真实平台稳定标识") String platformKey,
        @NotNull @Schema(description = "已读取的平台 CAS") Long expectedVersion,
        @NotNull @Schema(description = "后台目录阶段") SocialPlatformCatalogStageEnum catalogStage,
        @Schema(description = "是否允许记录账号") boolean allowAddAccount,
        @Schema(description = "是否允许准备发布包") boolean allowPrepare,
        @Schema(description = "是否允许提交到平台") boolean allowSubmit,
        @Size(max = 500) @Schema(description = "停用或暂停原因") String disabledReason,
        @NotBlank @Size(max = 500) @Schema(description = "变更原因，不含秘密") String reason
) {}
