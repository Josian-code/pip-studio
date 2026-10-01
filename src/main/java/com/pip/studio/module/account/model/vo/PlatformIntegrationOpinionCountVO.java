package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformIntegrationOpinionCountDTO;
import io.swagger.v3.oas.annotations.media.Schema;

/** 同一范围下独立意见涉及的不同材料数；同一材料可有相反意见。 */
public record PlatformIntegrationOpinionCountVO(
        @Schema(description = "材料意见的单一核对范围") String scope,
        @Schema(description = "人工意见，不是正式批准") String decision,
        @Schema(description = "该决定涉及的不同材料数量，十进制字符串") String submissionCount
) {
    /** 只映射意见数量，不导出任何通过判断。 */
    public static PlatformIntegrationOpinionCountVO from(PlatformIntegrationOpinionCountDTO value) {
        return new PlatformIntegrationOpinionCountVO(value.getScope(), value.getDecision(),
                String.valueOf(value.getSubmissionCount()));
    }
}
