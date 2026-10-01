package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformControlledDraftReceiptDTO;
import com.pip.studio.module.publish.model.vo.PublishDeliveryEvidenceVO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 受控回执登记只读摘要，不代表规则验证通过、灰度或生效。 */
public record PlatformControlledDraftReceiptVO(
        @Schema(description = "追加式登记 ID") String id,
        @Schema(description = "原请求 UUID") String requestId,
        @Schema(description = "测试 Workspace ID") String workspaceId,
        @Schema(description = "平台场景键") String sceneKey,
        @Schema(description = "草稿规则版本 ID") String ruleBundleId,
        @Schema(description = "草稿规则摘要") String ruleHash,
        @Schema(description = "登记时规则 CAS") String ruleVersion,
        @Schema(description = "登记时场景 CAS") String sceneVersion,
        @Schema(description = "副作用检查所用资格 ID") String testGrantId,
        @Schema(description = "经 publish Owner 核对的已发生草稿回执，不含原文与凭据")
        PublishDeliveryEvidenceVO evidence,
        @Schema(description = "服务端登记时间") LocalDateTime createTime
) {
    public static PlatformControlledDraftReceiptVO from(PlatformControlledDraftReceiptDTO value) {
        return new PlatformControlledDraftReceiptVO(String.valueOf(value.id()), value.requestId(),
                String.valueOf(value.workspaceId()), value.sceneKey(), String.valueOf(value.ruleBundleId()),
                value.ruleHash(), String.valueOf(value.ruleVersion()), String.valueOf(value.sceneVersion()),
                String.valueOf(value.testGrantId()), PublishDeliveryEvidenceVO.from(value.evidence()),
                value.createTime());
    }
}
