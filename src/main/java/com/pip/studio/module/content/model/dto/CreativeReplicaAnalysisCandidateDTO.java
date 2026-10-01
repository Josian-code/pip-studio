package com.pip.studio.module.content.model.dto;

import java.util.List;

/**
 * 待用户审阅的 AI 复刻方法候选；来源声称尚未事实核验，不是用户采用或原创授权。
 *
 * @param sourceFacts 带已读片段锚点的原文事实线索
 * @param sourceOpinions 带已读片段锚点的原文观点
 * @param method 模型推断的可借鉴表达方法，不是原文事实
 * @param originalBrief 结合用户当前意图的原创建议
 * @param uncertainties 来源缺口与待核验项
 */
public record CreativeReplicaAnalysisCandidateDTO(List<SourceClaim> sourceFacts,
        List<SourceClaim> sourceOpinions, Method method, String originalBrief, List<String> uncertainties) {
    /** 引文锚点只证明片段曾出现，不能证明 claim 的解释或现实真实性。 */
    public record SourceClaim(String claim, String evidenceExcerpt) {
    }

    /** 与来源声称分离的结构推断。 */
    public record Method(String angle, String structure, String rhythm, String expression) {
    }
}
