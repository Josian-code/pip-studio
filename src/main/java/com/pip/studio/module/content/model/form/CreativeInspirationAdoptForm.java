package com.pip.studio.module.content.model.form;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.pip.studio.module.content.model.dto.CreativeRequirementsDTO;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 临时方向、原热点或订阅灵感的采用意图；来源身份只能由服务端读取。 */
public record CreativeInspirationAdoptForm(
        @NotNull @Positive @Schema(description = "明确 Workspace") Long workspaceId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
        @Schema(description = "永久采用幂等键，重复请求必须保持输入不变") String requestId,
        @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
        @Schema(description = "候选采用时必填，原热点直采时为空") String sessionId,
        @Positive @Schema(description = "会话中选中候选 ID，直采时为空") Long candidateId,
        @Positive @Schema(description = "原热点直采时必填，候选采用时为空") Long hotspotItemId,
        @Positive @Schema(description = "订阅灵感直采时必填，候选和热点直采时为空") Long channelItemId,
        @NotNull @Schema(description = "social/general") CreationModeEnum creationMode,
        @Positive @Schema(description = "社交模式账号，可后续补齐；通用模式为空") Long accountId,
        @Positive @Schema(description = "已选账号的身份版本") Integer expectedIdentityVersion,
        @PositiveOrZero @Schema(description = "已选账号的画像版本") Integer expectedProfileVersion,
        @Schema(description = "目标 article/image/video/audio，可后续选择，与来源类型无关") CreationContentTypeEnum contentType,
        @Size(max = 4000) @Schema(description = "用户修改后的角度，空值继承选中候选") String userAngle,
        @Valid @Schema(description = "新建时的本次临时约束；更新已有 Brief 时继承原条件") CreativeRequirementsDTO requirements,
        @Positive @Schema(description = "从创作工作区采用时的原 Brief ID；新建时为空") Long briefId,
        @PositiveOrZero @Schema(description = "更新原 Brief 必填的头 CAS 版本；新建时为空") Long expectedVersion,
        @Valid @Schema(description = "从创作入口首次采用时的完整未保存输入；已有 Brief 时为空") CreativeBriefInputDTO initialInput,
        @Pattern(regexp = "hotspot|subscription")
        @Schema(description = "候选会话来源；省略保留原 hotspot 契约") String sessionKind
) {
}
