package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 订阅发现目录项。
 */
@Value
@Builder
@Schema(name = "InspirationDiscoveryVO", description = "订阅发现目录项")
public class InspirationDiscoveryVO {

    Long channelId;
    Long platformId;
    String channelKey;
    String channelName;
    String channelDescription;
    String iconSourceUrl;
    String iconStorageKey;
    String entryType;
    Boolean followable;
    @Schema(description = "当前是否允许创建订阅")
    Boolean subscriptionAvailable;
    Boolean hasSnapshot;
    @Schema(description = "订阅状态：available-可订阅，maintenance-维护中")
    String subscriptionStatus;
    String templateSchemaJson;
    String templateVersion;
    String templateRoute;
    String templateProviderType;
    String templateDescription;
    String templateExample;
    String templateMaintainersJson;
    String templateRuntimeRequirementsJson;
    String homeUrl;
    String platformKey;
    String platformName;
    String logoSourceUrl;
    String logoStorageKey;
    String recommendedType;
    String recommendationReason;
    Long subscriberCount;
    Boolean followed;
}
