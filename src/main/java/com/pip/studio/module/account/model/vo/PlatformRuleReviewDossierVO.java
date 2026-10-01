package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.PlatformRuleReviewDossierDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 审核材料来源与当前规则的只读对照，不返回最终审批资格。 */
public record PlatformRuleReviewDossierVO(
        PlatformRuleTransitionVO transition, String currentRuleStatus,
        @Schema(description = "当前规则 CAS，十进制字符串") String currentRuleVersion,
        @Schema(description = "当前场景 CAS，十进制字符串") String currentSceneVersion,
        @Schema(description = "冻结的原评审引用和原 CAS 是否一致，不证明评审结论真实") boolean sourceReviewLinked,
        @Schema(description = "当前规则摘要、CAS 和场景 CAS 是否仍与转移事件匹配") boolean currentSnapshotMatches,
        @Schema(description = "转移前原 CAS 的逐范围意见数量，不是正式验证结论")
        List<PlatformIntegrationOpinionCountVO> originalMaterialOpinions
) {
    /** 大整数仅以十进制字符串交付前端。 */
    public static PlatformRuleReviewDossierVO from(PlatformRuleReviewDossierDTO value) {
        return new PlatformRuleReviewDossierVO(PlatformRuleTransitionVO.from(value.transition()),
                value.currentRuleStatus(),
                value.currentRuleVersion() == null ? null : String.valueOf(value.currentRuleVersion()),
                value.currentSceneVersion() == null ? null : String.valueOf(value.currentSceneVersion()),
                value.sourceReviewLinked(), value.currentSnapshotMatches(),
                value.originalMaterialOpinions().stream().map(PlatformIntegrationOpinionCountVO::from).toList());
    }
}
