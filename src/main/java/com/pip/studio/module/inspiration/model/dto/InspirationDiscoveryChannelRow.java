package com.pip.studio.module.inspiration.model.dto;

import lombok.Data;

/**
 * 订阅发现目录查询行。
 */
@Data
public class InspirationDiscoveryChannelRow {

    private Long channelId;
    private Long platformId;
    private String channelKey;
    private String channelName;
    private String channelDescription;
    private String iconSourceUrl;
    private String iconStorageKey;
    private String entryType;
    private Boolean subscriptionEnabled;
    private Boolean hasSnapshot;
    private Boolean followable;
    private String lifecycleStatus;
    private String configStatus;
    private String complianceStatus;
    private Boolean manualRequired;
    private String templateSchemaJson;
    private String templateVersion;
    private String templateRoute;
    private String templateProviderType;
    private String templateDescription;
    private String templateExample;
    private String templateMaintainersJson;
    private String templateRuntimeRequirementsJson;
    private String homeUrl;
    private String platformKey;
    private String platformName;
    private String logoSourceUrl;
    private String logoStorageKey;
    private String recommendedType;
    private Long subscriberCount;
    private Boolean followed;
}
