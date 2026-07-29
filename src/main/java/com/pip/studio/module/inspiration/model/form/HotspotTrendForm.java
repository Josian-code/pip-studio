package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 热点趋势查询参数。
 */
@Data
@Schema(name = "HotspotTrendForm", description = "热点趋势查询参数")
public class HotspotTrendForm {

    @Schema(description = "热点 ID")
    private Long itemId;

    @Schema(description = "热点稳定 key")
    private String hotspotKey = "";

    @Schema(description = "渠道 key")
    private String channelKey = "";

    @Schema(description = "排名范围，global=全网排名、channel=当前平台热榜排名")
    private String rankScope = "global";

    @Schema(description = "原文 URL")
    private String url = "";

    @Schema(description = "时间范围，6h/24h/7d")
    private String timeRange = "24h";

}
