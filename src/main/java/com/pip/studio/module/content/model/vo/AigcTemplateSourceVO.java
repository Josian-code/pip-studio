package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 模板来源摘要。
 */
@Value
@Builder
@Schema(name = "AigcTemplateSourceVO", description = "AIGC 模板来源摘要")
public class AigcTemplateSourceVO {

    @Schema(description = "分类")
    String category;

    @Schema(description = "展示名")
    String label;

    @Schema(description = "模板名称")
    String name;

    @Schema(description = "预览 key")
    String previewKey;

    @Schema(description = "预览类型")
    String previewKind;

    @Schema(description = "模板元信息")
    AigcTemplateMetaVO meta;
}
