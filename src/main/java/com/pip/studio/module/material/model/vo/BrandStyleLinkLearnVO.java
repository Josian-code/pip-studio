package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 链接风格学习响应。
 */
@Value
@Builder
@Schema(name = "BrandStyleLinkLearnVO", description = "链接风格学习响应")
public class BrandStyleLinkLearnVO {

    @Schema(description = "是否提交成功")
    Boolean ok;

    @Schema(description = "结果文案")
    String message;

    @Schema(description = "学习生成的主题 key")
    String themeKey;

    @Schema(description = "学习状态")
    String status;
}
