package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 媒体资产响应。
 */
@Value
@Builder
@Schema(name = "MediaAssetVO", description = "媒体资产响应")
public class MediaAssetVO {

    @Schema(description = "媒体资产 ID")
    Long mediaAssetId;

    @Schema(description = "内容资产 ID")
    Long contentItemId;

    @Schema(description = "平台账号 ID")
    Long platformAccountId;

    @Schema(description = "资产类型")
    String assetType;

    @Schema(description = "来源类型")
    String sourceType;

    @Schema(description = "存储类型")
    String storageKind;

    @Schema(description = "存储 Key")
    String storageKey;

    @Schema(description = "公开访问 URL")
    String publicUrl;

    @Schema(description = "文件名")
    String fileName;

    @Schema(description = "内容类型")
    String contentType;

    @Schema(description = "字节大小")
    Long sizeBytes;

    @Schema(description = "宽度")
    Integer width;

    @Schema(description = "高度")
    Integer height;

    @Schema(description = "记录状态")
    String status;

    @Schema(description = "扩展元数据 JSON")
    String metaJson;
}
