package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleTransitionDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 规则进入审核中的原请求恢复结果；不表示通过审核。 */
public record PlatformRuleTransitionVO(
        String id, String requestId, String workspaceId, String sceneKey,
        String ruleBundleId, String ruleHash, String sceneVersion,
        String ruleVersionBefore, String ruleVersionAfter,
        String beforeStatus, String afterStatus, String reviewId,
        @Schema(description = "实际操作者，十进制字符串") String operatorUserId,
        LocalDateTime createTime, String productionApprovalId
) {
    /** 大整数保持十进制字符串，不通过 JSON number 损失精度。 */
    public static PlatformRuleTransitionVO from(PlatformRuleTransitionDTO value) {
        return new PlatformRuleTransitionVO(String.valueOf(value.id()), value.requestId(),
                String.valueOf(value.workspaceId()), value.sceneKey(), String.valueOf(value.ruleBundleId()),
                value.ruleHash(), String.valueOf(value.sceneVersion()),
                String.valueOf(value.ruleVersionBefore()), String.valueOf(value.ruleVersionAfter()),
                value.beforeStatus(), value.afterStatus(), String.valueOf(value.reviewId()),
                String.valueOf(value.operatorUserId()), value.createTime(),
                value.productionApprovalId() == null ? null : String.valueOf(value.productionApprovalId()));
    }
}
