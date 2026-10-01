package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 贴图图片动作响应。
 */
@Value
@Builder
@Schema(name = "StickerPostImageResultVO", description = "贴图图片动作响应")
public class StickerPostImageResultVO {

    Boolean ok;
    String url;
    String name;
    Long commandId;
    Long contentItemId;
    String mediaAssetId;
    String message;
}
