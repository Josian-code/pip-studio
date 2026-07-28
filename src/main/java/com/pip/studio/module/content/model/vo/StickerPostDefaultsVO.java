package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 贴图默认配置响应。
 */
@Value
@Builder
@Schema(name = "StickerPostDefaultsVO", description = "贴图默认配置响应")
public class StickerPostDefaultsVO {

    Integer imageCount;
    String ratio;
    Integer imageWidth;
    Integer imageHeight;
    String sizeLabel;
    Integer captionWords;
    String notes;
}
