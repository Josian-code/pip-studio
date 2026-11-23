package com.pip.studio.module.inspiration.model.form;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import com.pip.studio.common.enums.CreationModeEnum;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.content.model.dto.CreativeBriefInputDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** 用户明确发起的一轮临时发散；不接受客户端正文、画像或 Prompt。 */
public record SubscriptionExpansionPrepareForm(
        @NotNull @Positive @Schema(description = "明确 Workspace") Long workspaceId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{8}(?:-[a-f0-9]{4}){3}-[a-f0-9]{12}")
        @Schema(description = "永久准备请求 UUID；重试保持原输入") String requestId,
        @NotNull @Positive @Schema(description = "本人当前可读订阅条目") Long channelItemId,
        @NotNull @Schema(description = "social/general，不读取隐含激活账号") CreationModeEnum creationMode,
        @Positive @Schema(description = "社交发散必填；通用为空") Long accountId,
        @Positive @Schema(description = "已选账号当前身份版本") Integer expectedIdentityVersion,
        @PositiveOrZero @Schema(description = "已选账号当前画像版本") Integer expectedProfileVersion,
        @NotNull @Schema(description = "目标形式仅是表达提示，与来源形式无关") CreationContentTypeEnum contentType,
        @Size(max = 2000) @Schema(description = "本次关注方向或临时要求") String userRequirements,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Positive @Schema(description = "仅热点发散内部冻结的归一热点 ID；订阅请求不得填写") Long hotspotItemId,
        @Valid @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "创作页本次输入；服务端校验账号版本并合并有效条件，不接受客户端画像快照")
        CreativeBriefInputDTO creationInput
) {
    public SubscriptionExpansionPrepareForm(Long workspaceId, String requestId, Long channelItemId,
            CreationModeEnum creationMode, Long accountId, Integer expectedIdentityVersion,
            Integer expectedProfileVersion, CreationContentTypeEnum contentType, String userRequirements) {
        this(workspaceId, requestId, channelItemId, creationMode, accountId, expectedIdentityVersion,
                expectedProfileVersion, contentType, userRequirements, null, null);
    }
}
