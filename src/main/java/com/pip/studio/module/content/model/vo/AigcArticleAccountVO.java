package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * AIGC 文章账号摘要。
 */
@Value
@Builder
@Schema(name = "AigcArticleAccountVO", description = "AIGC 文章账号摘要")
public class AigcArticleAccountVO {

    @Schema(description = "账号 ID")
    Long id;

    @Schema(description = "账号名称")
    String name;

    @Schema(description = "默认主题")
    String defaultTheme;

    @Schema(description = "默认主题展示名")
    String defaultThemeLabel;
}
