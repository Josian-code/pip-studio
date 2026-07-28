package com.pip.studio.module.tool.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * AI 工具卡片响应。
 */
@Value
@Builder
@Schema(name = "AiToolItemVO", description = "AI 工具卡片响应")
public class AiToolItemVO {

    @Schema(description = "工具 ID")
    String id;

    @Schema(description = "工具名称")
    String name;

    @Schema(description = "工具描述")
    String description;

    @Schema(description = "按钮文案")
    String actionLabel;

    @Schema(description = "主展示菜单 Key，字段名沿用 category 以兼容前端")
    String category;

    @Schema(description = "工具所属菜单 Key 列表，字段名沿用 categoryKeys 以兼容前端")
    List<String> categoryKeys;

    @Schema(description = "工具所属菜单 Key 列表")
    List<String> menuKeys;

    @Schema(description = "工具域名")
    String domain;

    @Schema(description = "是否默认收藏")
    Boolean favorite;

    @Schema(description = "图标 Key，由前端映射为 lucide 图标")
    String iconKey;

    @Schema(description = "外部工具 Logo 地址")
    String logoUrl;

    @Schema(description = "工具摘要信息")
    String meta;

    @Schema(description = "隐藏媒体类型：text、image、video、audio")
    List<String> mediaTypes;

    @Schema(description = "审核状态：approved、pending、rejected")
    String reviewStatus;

    @Schema(description = "场景 Key")
    String scene;

    @Schema(description = "工具所属场景 Key 列表，用于同一工具出现在多个采集场景")
    List<String> sceneKeys;

    @Schema(description = "工具来源：external 或 internal")
    String source;

    @Schema(description = "工具标签")
    List<AiToolTagVO> tags;

    @Schema(description = "外部工具访问地址")
    String url;
}
