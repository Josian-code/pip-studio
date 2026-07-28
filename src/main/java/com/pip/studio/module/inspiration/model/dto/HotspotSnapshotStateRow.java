package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 平台或渠道权威快照新鲜度摘要。
 */
@Data
public class HotspotSnapshotStateRow {

    private Long activeChannelCount;
    private Long freshChannelCount;
    private LocalDateTime latestSnapshotTime;
}
