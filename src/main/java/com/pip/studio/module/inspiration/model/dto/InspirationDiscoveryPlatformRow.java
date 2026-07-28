package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * RSS 发现平台分页查询行。
 */
@Data
public class InspirationDiscoveryPlatformRow {

    private Long platformId;
    private String platformKey;
    private String platformName;
    private String platformType;
    private String subscriptionTypeKeys;
    private String homeUrl;
    private String logoSourceUrl;
    private String logoStorageKey;
    private Long channelCount;
    private Long subscriberCount;
}
