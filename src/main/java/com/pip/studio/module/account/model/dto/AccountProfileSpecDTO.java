package com.pip.studio.module.account.model.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 平台中立的长期画像，不包含本次尺寸、临时提示或平台发送规则。 */
public record AccountProfileSpecDTO(
        @Size(max = 4000) @Schema(description = "IP 定位，可空") String positioning,
        @Size(max = 128) @Schema(description = "主要领域，可空，不限制账号只能创作该领域") String domain,
        @Size(max = 50) @Schema(description = "主题或栏目方向，最多 50 条，可空")
        List<@NotBlank @Size(max = 160) String> topics,
        @Size(max = 4000) @Schema(description = "目标受众，可空") String audience,
        @Size(max = 64) @Schema(description = "BCP 47 语言标签，可空") String languageTag,
        @Size(max = 128) @Schema(description = "写作人格标识或描述，可空") String writingPersona,
        @Size(max = 8000) @Schema(description = "写作风格，可空") String writingStyle,
        @Size(max = 4000) @Schema(description = "视觉风格，可空") String visualStyle,
        @Valid @Schema(description = "长期表达偏好，不覆盖权限或平台硬约束") Constraints constraints
) {
    /** 已实现的长期表达条件，客户端不得传可执行表达式。 */
    public record Constraints(
            @Size(max = 1000) @Schema(description = "语气偏好，可空") String tone,
            @Size(max = 8000) @Schema(description = "补充要求，可空") String notes,
            @Size(max = 100) @Schema(description = "用户明确的禁用表达，最多 100 条，可空")
            List<@NotBlank @Size(max = 200) String> avoidTerms,
            @Size(max = 100) @Schema(description = "用户要求保留的事实或表达，最多 100 条，可空")
            List<@NotBlank @Size(max = 500) String> mustPreserve
    ) {
    }
}
