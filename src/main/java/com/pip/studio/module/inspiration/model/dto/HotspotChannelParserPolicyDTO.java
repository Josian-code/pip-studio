package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 热点渠道 Feed 解析策略快照。
 */
@Value
@Builder
public class HotspotChannelParserPolicyDTO {

    Long channelId;

    String channelKey;

    String channelName;

    String collectMode;

    String primaryEngine;

    String fallbackEngine;

    String shadowEngine;

    String configJson;

    Long operatorUserId;

    LocalDateTime updateTime;
}
