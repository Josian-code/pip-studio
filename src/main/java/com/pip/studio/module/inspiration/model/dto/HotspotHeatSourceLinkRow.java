package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * 增量热度重算所需的热点来源关系。
 */
@Data
public class HotspotHeatSourceLinkRow {

    private Long hotspotItemId;
    private Long channelItemId;
    private Long channelId;
}
