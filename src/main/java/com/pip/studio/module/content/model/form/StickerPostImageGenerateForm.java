package com.pip.studio.module.content.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 贴图图片生成请求。
 */
@Data
@Schema(name = "StickerPostImageGenerateForm", description = "贴图图片生成请求")
public class StickerPostImageGenerateForm {

    private Long commandId;
    private Long contentItemId;
    private String prompt;
    private String ratio;
}
