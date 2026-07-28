package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 热点原文按需预览请求。
 */
@Data
@Schema(name = "HotspotArticlePreviewForm", description = "热点原文按需预览请求")
public class HotspotArticlePreviewForm {

    @Schema(description = "热点条目 ID，传入后默认使用热点外链")
    private Long itemId;

    @Schema(description = "热点稳定 key")
    private String hotspotKey;

    @Schema(description = "渠道 key")
    private String channelKey;

    @Schema(description = "原文 URL；为空时读取热点条目的 URL")
    private String url;

    @Schema(description = "是否使用 Workspace 私有缓存；用户主动输入链接时建议为 true")
    private Boolean workspaceScoped;
}
