package com.pip.studio.module.content.model.vo;

import com.pip.studio.module.content.model.dto.CreativeCandidateProvenanceDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 候选归因白名单；模型分析和待核实事项仍是不可信文字，不能直接渲染 HTML。 */
public record CreativeCandidateProvenanceVO(
        @Schema(description = "归因格式版本") int schemaVersion,
        @Schema(description = "原生成 Job ID，十进制字符串") String jobId,
        @Schema(description = "原生成 Command ID，十进制字符串") String commandId,
        @Schema(description = "原完整生成条件摘要，不授权发送") String scopeHash,
        @Schema(description = "原输入和编辑基线") CreativeGenerationRequestVO request,
        @Schema(description = "基于已读资料的模型结构分析，不代表版权或事实保证") List<SourceThinkingVO> sourceThinking,
        @Schema(description = "模型报告的待核实事项，不代表风险完整覆盖") List<String> verificationNotes,
        @Schema(description = "正文引文对应的原来源快照 ID，十进制字符串；历史输出为空") String factSourceSnapshotId,
        @Schema(description = "经过原冻结文字定位验证的引用；不表示现实事实或解释已核验") List<FactReferenceVO> factReferences) {
    /** 只原生成候选具有此归因；采用后的工作稿通过 baseBodyId 引用候选。 */
    public static CreativeCandidateProvenanceVO from(CreativeCandidateProvenanceDTO dto) {
        return dto == null ? null : new CreativeCandidateProvenanceVO(dto.schemaVersion(), dto.jobId().toString(),
                dto.commandId().toString(), dto.scopeHash(), CreativeGenerationRequestVO.from(dto.request()),
                dto.sourceThinking().stream().map(value -> new SourceThinkingVO(value.sourceOrdinal(), value.structure())).toList(),
                dto.verificationNotes(), dto.factSourceSnapshotId() == null ? null : dto.factSourceSnapshotId().toString(),
                dto.factReferences() == null ? null : dto.factReferences().stream().map(ref ->
                        new FactReferenceVO(ref.sourceOrdinal(), ref.start(), ref.end(), ref.excerpt(), ref.claim())).toList());
    }

    public record SourceThinkingVO(
            @Schema(description = "原冻结输入中的来源序号，从 0 开始") int sourceOrdinal,
            @Schema(description = "模型提炼的结构，未经事实保证") String structure) {
    }

    public record FactReferenceVO(
            @Schema(description = "原冻结来源序号，从零开始") int sourceOrdinal,
            @Schema(description = "解析文本 UTF-16 起始偏移，包含") int start,
            @Schema(description = "解析文本 UTF-16 结束偏移，不包含") int end,
            @Schema(description = "已验证存在于原证据的短引文，不证明事实正确") String excerpt,
            @Schema(description = "生成正文中实际出现的对应文字") String claim) {
    }
}
