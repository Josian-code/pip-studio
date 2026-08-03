package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台目录数据状态。
 */
@Value
@Builder
public class InspirationAdminCatalogStatusVO {

    Long platformCount;
    Long channelCount;
    Long hotlistChannelCount;
    Long subscriptionChannelCount;
    Long dualCapabilityChannelCount;
    Long executableChannelCount;
    Long templateChannelCount;
    Long workspaceChannelCount;
    LocalDateTime latestPlatformUpdateTime;
    LocalDateTime latestChannelUpdateTime;
    LocalDateTime asOfTime;
}
