package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 平台内容变体响应。
 */
@Value
@Builder
@Schema(name = "PlatformContentVariantVO", description = "平台内容变体响应")
public class PlatformContentVariantVO {

    @Schema(description = "变体 ID")
    Long variantId;

    @Schema(description = "内容资产 ID")
    Long contentItemId;

    @Schema(description = "平台账号 ID")
    Long platformAccountId;

    @Schema(description = "平台标识")
    String platformKey;

    @Schema(description = "变体类型")
    String variantType;

    @Schema(description = "变体标题")
    String title;

    @Schema(description = "正文格式")
    String bodyFormat;

    @Schema(description = "正文 JSON")
    String bodyJson;

    @Schema(description = "变体状态")
    String status;

    @Schema(description = "外部引用 ID")
    String externalRefId;
}
