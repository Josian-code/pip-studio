package com.pip.studio.module.content.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 内容资产详情响应。
 */
@Value
@Builder
@Schema(name = "ContentItemDetailVO", description = "内容资产详情响应")
public class ContentItemDetailVO {

    @Schema(description = "内容资产")
    ContentItemVO item;

    @Schema(description = "主正文")
    ContentBodyVO primaryBody;

    @Schema(description = "全部正文")
    List<ContentBodyVO> bodies;

    @Schema(description = "平台变体")
    List<PlatformContentVariantVO> variants;

    @Schema(description = "媒体资产")
    List<MediaAssetVO> mediaAssets;

    @Schema(description = "当前内容作为源内容的关系")
    List<ContentRelationVO> outgoingRelations;

    @Schema(description = "当前内容作为目标内容的关系")
    List<ContentRelationVO> incomingRelations;
}
