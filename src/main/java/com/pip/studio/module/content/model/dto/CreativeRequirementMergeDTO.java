package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreativeBriefIssueEnum;
import com.pip.studio.common.enums.CreativeRequirementFieldEnum;
import com.pip.studio.common.enums.CreativeRequirementOriginEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 仅合并用户条件与长期画像，不包含尚未核实的平台/模型规格。 */
public record CreativeRequirementMergeDTO(
        @Schema(description = "有效条件；未指定技术规格仍为空，不擅自取平台默认尺寸")
        CreativeRequirementsDTO effective,
        @Schema(description = "每个条件的来源与是否不可静默覆盖") List<FieldOrigin> origins,
        @Schema(description = "已发现的结构或字面冲突，不代表完成语义和安全检查")
        List<CreativeBriefIssueEnum> issues) {
    /** 可信来源说明由服务器计算，不能从客户端传入。 */
    public record FieldOrigin(
            @Schema(description = "条件字段") CreativeRequirementFieldEnum field,
            @Schema(description = "user/account/default/combined") CreativeRequirementOriginEnum origin,
            @Schema(description = "必须保留的条件为 true；不等于平台授权") boolean protectedValue) {
    }
}
