package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 文章正文图片响应。
 */
@Value
@Builder
@Schema(name = "ArticleImageVO", description = "文章正文图片响应")
public class ArticleImageVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "图片访问地址")
    String url;

    @Schema(description = "图片名称")
    String name;

    @Schema(description = "提示文案")
    String message;
}
