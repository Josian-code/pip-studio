package com.pip.studio.module.content.model.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.pip.studio.module.account.model.dto.AccountProfileSpecDTO;
import com.pip.studio.module.account.model.dto.AccountContentDefaultsDTO;
import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.common.enums.CreativeRequirementFieldEnum;
import com.pip.studio.common.enums.CreativeRequirementOriginEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 合并本次要求、账号偏好与平台建议；建议不等于平台硬约束或模型能力。 */
public record CreativeRequirementMergeDTO(
        @Schema(description = "有效条件；未指定技术规格仍为空，不擅自取平台默认尺寸")
        CreativeRequirementsDTO effective,
        @Schema(description = "每个条件的来源与是否不可静默覆盖") List<FieldOrigin> origins,
        @Schema(description = "已发现的结构或字面冲突，不代表完成语义和安全检查")
        List<CreativeBriefIssueEnum> issues,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "本次实际采用的文本或图片软偏好，按本次明确输入逐字段覆盖账号，技术尺寸另行校验")
        AccountProfileSpecDTO.MediaPreferences mediaPreferences,
        @JsonInclude(JsonInclude.Include.NON_NULL)
        @Schema(description = "本次采用的账号/平台图片默认，比例在冻结时解析为真实像素；未来形式不采用")
        AccountContentDefaultsDTO contentDefaults) {
    /** 保持已冻结历史结构，新默认字段为空时不写入 JSON。 */
    public CreativeRequirementMergeDTO(CreativeRequirementsDTO effective, List<FieldOrigin> origins,
            List<com.pip.studio.common.enums.CreativeBriefIssueEnum> issues,
            AccountProfileSpecDTO.MediaPreferences mediaPreferences) {
        this(effective, origins, issues, mediaPreferences, null);
    }
    /** 可信来源说明由服务器计算，不能从客户端传入。 */
    public record FieldOrigin(
            @Schema(description = "条件字段") CreativeRequirementFieldEnum field,
            @Schema(description = "user/account/platform/default/combined") CreativeRequirementOriginEnum origin,
            @Schema(description = "必须保留的条件为 true；不等于平台授权") boolean protectedValue) {
    }
}
