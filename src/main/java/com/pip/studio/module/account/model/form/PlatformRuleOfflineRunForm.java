package com.pip.studio.module.account.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;

/** 登记离线验证的原请求条件；服务端重新执行检查，不接受客户端自报的通过结果。 */
public record PlatformRuleOfflineRunForm(
        @NotNull @Pattern(regexp = "[a-f0-9]{8}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{4}-[a-f0-9]{12}")
        @Schema(description = "同一管理员范围内永久唯一的原请求 UUID，结果不明时按此键只读回查")
        String requestId,
        @NotNull @Valid @Schema(description = "明确场景、规则 CAS/摘要和有界合成样例")
        PlatformRuleOfflineCheckForm check
) {}
