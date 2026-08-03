package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 资讯选题后台目录状态聚合行。
 */
@Data
public class InspirationAdminCatalogStatusRow {

    private Long platformCount;
    private Long channelCount;
    private Long hotlistChannelCount;
    private Long subscriptionChannelCount;
    private Long dualCapabilityChannelCount;
    private Long executableChannelCount;
    private Long templateChannelCount;
    private Long workspaceChannelCount;
    private LocalDateTime latestPlatformUpdateTime;
    private LocalDateTime latestChannelUpdateTime;
}
