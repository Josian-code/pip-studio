package com.pip.studio.module.material.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 素材资产响应。
 */
@Value
@Builder
@Schema(name = "MaterialAssetVO", description = "素材资产响应")
public class MaterialAssetVO {

    @Schema(description = "素材资产 ID")
    Long materialAssetId;

    @Schema(description = "工作空间 ID")
    Long workspaceId;

    @Schema(description = "内容资产 ID")
    Long contentItemId;

    @Schema(description = "资产类型")
    String assetType;

    @Schema(description = "来源类型")
    String sourceType;

    @Schema(description = "业务文件完整公开访问 URL")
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
}
