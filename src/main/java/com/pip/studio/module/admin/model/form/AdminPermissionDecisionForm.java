package com.pip.studio.module.admin.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;

/** 确认/取消只能引用原准备结果，不能在确认请求中替换授权对象或内容。 */
public record AdminPermissionDecisionForm(
        @NotNull @Positive @Schema(description = "原准备返回的 Command ID") Long commandId,
        @NotBlank @Pattern(regexp = "[a-f0-9]{64}")
        @Schema(description = "用户查看的原授权摘要") String scopeHash
) {}
