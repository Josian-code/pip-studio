package com.pip.studio.module.publish.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 公众号贴图草稿图片项。
 */
@Data
@Schema(name = "WechatStickerPostDraftImageForm", description = "公众号贴图草稿图片项")
public class WechatStickerPostDraftImageForm {

    @Schema(description = "图片 URL")
    private String url;

    @Schema(description = "图片路径")
    private String path;

    @Schema(description = "图片名称")
    private String name;

    @Schema(description = "生成状态")
    private String status;

    @Schema(description = "错误信息")
    private String error;

    @Schema(description = "提示信息")
    private String message;
}
