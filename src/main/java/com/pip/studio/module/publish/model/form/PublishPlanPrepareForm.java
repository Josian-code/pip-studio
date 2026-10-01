package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.util.List;

/** 只保存明确目标意向，不接受客户端平台键、规则内容或已确认标记。 */
public record PublishPlanPrepareForm(
        @NotNull @Positive @Schema(description = "明确空间") Long workspaceId,
        @NotNull @Pattern(regexp = "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
        @Schema(description = "空间内永久请求 UUID；超时重试原样保留") String requestId,
        @NotNull @Positive @Schema(description = "原定稿正文 ID") Long contentBodyId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "用户看到的原定稿摘要") String expectedBodyHash,
        @NotNull @Size(min = 1, max = 50) @Schema(description = "本批 1～50 个平台目标，次序不参与语义")
        List<@NotNull @Valid Target> targets) {

    /** 场景决定真实交付动作，客户端不能把保存草稿改成公开发布。 */
    public record Target(
            @NotNull @Positive @Schema(description = "明确账号 ID") Long accountId,
            @NotNull @Positive @Schema(description = "用户查看的账号身份版本") Integer expectedIdentityVersion,
            @NotNull @Pattern(regexp = "[a-zA-Z][a-zA-Z0-9_.:-]{0,127}") @Schema(description = "明确场景键") String sceneKey,
            @NotNull @PositiveOrZero @Schema(description = "用户查看的场景 CAS") Long expectedSceneVersion,
            @Positive @Schema(description = "可选受限联调资格 ID；仅草稿规则与签发人本人可用") Long testGrantId) {
    }
}
