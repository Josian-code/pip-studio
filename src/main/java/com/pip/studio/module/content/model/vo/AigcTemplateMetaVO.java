package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 模板元信息。
 */
@Value
@Builder
@Schema(name = "AigcTemplateMetaVO", description = "AIGC 模板元信息")
public class AigcTemplateMetaVO {

    @Schema(description = "主题色文本")
    String themeColors;
}
