package com.pip.studio.module.inspiration.model.dto;

import java.util.List;
import io.swagger.v3.oas.annotations.media.Schema;

/** 单个可采用临时方向；候选不是平台成品，来源类型不约束输出形式。 */
public record SubscriptionExpansionCandidateDTO(
        @Schema(description = "会话内正整数候选 ID") Long candidateId,
        @Schema(description = "方向标题") String angleTitle,
        @Schema(description = "核心观点，生成建议不是来源事实") String coreViewpoint,
        @Schema(description = "目标受众建议") String audienceHint,
        @Schema(description = "表达方法") String approach,
        @Schema(description = "少量结构要点") List<String> outline,
        @Schema(description = "服务端限定的原始来源引用，不接受模型编造链接") List<String> evidenceRefs,
        @Schema(description = "待核实信息及素材/授权风险") List<String> riskNotes
) {
}
