package com.pip.studio.module.content.model.dto;

import com.pip.studio.module.content.model.dto.CreativeArticleOutputDTO.SourceThinking;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 随不可变候选保存的生成归因；不把原工作行的后续状态当成生成基线。 */
public record CreativeCandidateProvenanceDTO(
        @Min(1) @Max(1) @Schema(description = "归因格式版本，目前为 1") int schemaVersion,
        @NotNull @Positive @Schema(description = "唯一生成 Job") Long jobId,
        @NotNull @Positive @Schema(description = "已确认 Command") Long commandId,
        @NotNull @Pattern(regexp = "[a-f0-9]{64}") @Schema(description = "原完整生成条件摘要") String scopeHash,
        @NotNull @Valid @Schema(description = "原输入和工作基线") CreativeGenerationRequestDTO request,
        @NotNull @Size(max = 20) @Schema(description = "原来源结构分析，未经事实或版权保证")
        List<@NotNull @Valid SourceThinking> sourceThinking,
        @NotNull @Size(max = 20) @Schema(description = "模型报告的待核实事项")
        List<@NotBlank @Size(max = 2000) String> verificationNotes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        @Positive @Schema(description = "正文引文关联的原不可变来源快照 ID；历史输出为空") Long factSourceSnapshotId,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        @Size(max = 40) @Schema(description = "仅从原冻结证据验证过的正文短句和引文定位；不证明事实真实性")
        List<@NotNull @Valid CreativeFactReferenceDTO> factReferences) {

    /** 历史候选无引文定位，不添加空字段改变其原 JSON 摘要。 */
    public CreativeCandidateProvenanceDTO(int schemaVersion, Long jobId, Long commandId, String scopeHash,
            CreativeGenerationRequestDTO request, List<SourceThinking> sourceThinking, List<String> verificationNotes) {
        this(schemaVersion, jobId, commandId, scopeHash, request, sourceThinking, verificationNotes, null, null);
    }
    @Override
    public String toString() {
        return "CreativeCandidateProvenanceDTO[jobId=" + jobId + "]";
    }
}
