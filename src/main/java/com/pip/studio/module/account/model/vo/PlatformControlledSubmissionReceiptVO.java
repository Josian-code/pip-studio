package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformControlledSubmissionReceiptDTO;
import com.pip.studio.module.publish.model.vo.PublishDeliveryEvidenceVO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 投稿受理的受控登记；与后续平台审核结果分开。 */
public record PlatformControlledSubmissionReceiptVO(
        @Schema(description = "追加式登记 ID") String id,
        @Schema(description = "原请求 UUID") String requestId,
        @Schema(description = "测试 Workspace ID") String workspaceId,
        @Schema(description = "场景键") String sceneKey,
        @Schema(description = "规则版本 ID") String ruleBundleId,
        @Schema(description = "规则摘要") String ruleHash,
        @Schema(description = "规则 CAS") String ruleVersion,
        @Schema(description = "场景 CAS") String sceneVersion,
        @Schema(description = "原资格 ID") String testGrantId,
        @Schema(description = "按 deliveryAction 区分平台受理与用户交接记录，不含公开结论") PublishDeliveryEvidenceVO evidence,
        @Schema(description = "登记时间") LocalDateTime createTime
) {
    public static PlatformControlledSubmissionReceiptVO from(PlatformControlledSubmissionReceiptDTO value) {
        return new PlatformControlledSubmissionReceiptVO(String.valueOf(value.id()), value.requestId(),
                String.valueOf(value.workspaceId()), value.sceneKey(), String.valueOf(value.ruleBundleId()),
                value.ruleHash(), String.valueOf(value.ruleVersion()), String.valueOf(value.sceneVersion()),
                String.valueOf(value.testGrantId()), PublishDeliveryEvidenceVO.from(value.evidence()),
                value.createTime());
    }
}
