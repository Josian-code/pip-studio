package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * 热度重算的渠道榜单容量上下文，仅聚合元数据标量，不加载无关历史条目。
 */
@Data
public class HotspotHeatChannelCapacityRow {

    /** 渠道 ID。 */
    private Long channelId;

    /** 原有有效来源范围内去重后的 sourceTopN JSON 值，保留 Java 取整和默认值语义。 */
    private String sourceTopNsJson;
}
