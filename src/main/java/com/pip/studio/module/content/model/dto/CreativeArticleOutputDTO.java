package com.pip.studio.module.content.model.dto;

import com.pip.studio.common.enums.CreationContentTypeEnum;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.util.List;

/** neutral-article-draft-v1 的严格模型输出；不是可执行指令或完成事实。 */
public record CreativeArticleOutputDTO(
        @NotNull @Min(1) @Max(1) @Schema(description = "输出版本，必须为 1") Integer schemaVersion,
        @NotNull @Schema(description = "必须为 article") CreationContentTypeEnum contentType,
        @NotBlank @Size(max = 1000) @Schema(description = "中立标题") String title,
        @NotBlank @Size(max = 200000) @Schema(description = "平台中立 Markdown") String markdown,
        @NotNull @Size(max = 20) @Schema(description = "依据已读来源提炼的结构，不证明版权或事实正确")
        List<@NotNull @Valid SourceThinking> sourceThinking,
        @NotNull @Size(max = 20) @Schema(description = "模型报告的待核实事项，不代表风险完整覆盖")
        List<@NotBlank @Size(max = 2000) String> verificationNotes,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL)
        @Size(max = 40) @Schema(description = "新证据协议的正文定位；历史协议为空，仅证明引文位置，不证明事实正确")
        List<@NotNull @Valid CreativeFactReferenceDTO> factReferences) {

    /** 保持原协议的模型输出/历史构造方式；不向旧 JSON 添加空字段。 */
    public CreativeArticleOutputDTO(Integer schemaVersion, CreationContentTypeEnum contentType, String title,
            String markdown, List<SourceThinking> sourceThinking, List<String> verificationNotes) {
        this(schemaVersion, contentType, title, markdown, sourceThinking, verificationNotes, null);
    }

    public record SourceThinking(
            @NotNull @Min(0) @Max(19) @Schema(description = "原输入来源序号") Integer sourceOrdinal,
            @NotBlank @Size(max = 4000) @Schema(description = "只基于已读片段的结构分析") String structure) {
    }

    @Override
    public String toString() {
        return "CreativeArticleOutputDTO[contentType=" + contentType + "]";
    }
}
