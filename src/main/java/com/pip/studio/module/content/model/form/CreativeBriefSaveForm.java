package com.pip.studio.module.content.model.form;

import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

/** 完整替换草稿输入；服务端画像及最终状态不允许客户端写入。 */
public record CreativeBriefSaveForm(
        @NotNull @Positive @Schema(description = "明确空间 ID") Long workspaceId,
        @Positive @Schema(description = "编辑的 Brief ID，新建为空") Long briefId,
        @PositiveOrZero @Schema(description = "编辑必填的头 CAS 版本，新建为空") Long expectedVersion,
        @Pattern(regexp = "[A-Za-z0-9][A-Za-z0-9_.:-]{7,127}")
        @Schema(description = "新建必填的请求幂等键，编辑必须为空；不等于发散采用令牌") String creationRequestId,
        @Positive @Schema(description = "选择账号时必填的身份版本；无账号时必须为空") Integer expectedIdentityVersion,
        @PositiveOrZero @Schema(description = "选择账号时必填的画像版本；无账号时必须为空") Integer expectedProfileVersion,
        @NotNull @Valid @Schema(description = "完整草稿输入，null 软偏好表示继承") CreativeBriefInputDTO input) {
}
