package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformDeliveryObservationDTO;
import com.pip.studio.module.publish.model.vo.PublishDeliveryEvidenceVO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDateTime;

/** 本空间的只读投递观察，不可作为规则 validated 或 active 的单独证据。 */
public record PlatformDeliveryObservationVO(
        @Schema(description = "追加式记录 ID") String id,
        @Schema(description = "管理员原请求 UUID") String requestId,
        @Schema(description = "场景键") String sceneKey,
        @Schema(description = "规则版本 ID") String ruleBundleId,
        @Schema(description = "登记时规则摘要") String ruleHash,
        @Schema(description = "登记时规则 CAS，不表示发稿时状态") String ruleVersion,
        @Schema(description = "登记时场景 CAS，不表示发稿时状态") String sceneVersion,
        @Schema(description = "规则声明的适配器键；执行时版本仅取原 Attempt 快照") String adapterKey,
        @Schema(description = "经 publish Owner 核对的草稿回执引用，不含正文与第三方 ID")
        PublishDeliveryEvidenceVO evidence,
        @Schema(description = "服务端登记时间") LocalDateTime createTime
) {
    public static PlatformDeliveryObservationVO from(PlatformDeliveryObservationDTO value) {
        return new PlatformDeliveryObservationVO(String.valueOf(value.id()), value.requestId(),
                value.sceneKey(), String.valueOf(value.ruleBundleId()), value.ruleHash(),
                String.valueOf(value.ruleVersion()), String.valueOf(value.sceneVersion()),
                value.adapterKey(), PublishDeliveryEvidenceVO.from(value.evidence()), value.createTime());
    }
}
