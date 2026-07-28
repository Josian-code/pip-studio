package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 热点详情查询参数。
 */
@Data
@Schema(name = "HotspotDetailForm", description = "热点详情查询参数")
public class HotspotDetailForm {

    @Schema(description = "热点条目 ID，内部轻量索引 ID")
    private Long itemId;

    @Schema(description = "热点稳定 key")
    private String hotspotKey = "";

    @Schema(description = "渠道 key")
    private String channelKey = "";

    @Schema(description = "原文 URL")
    private String url = "";
}
