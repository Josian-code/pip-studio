package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * RSS 发现平台。
 */
@Value
@Builder
@Schema(name = "InspirationDiscoveryPlatformVO", description = "RSS 发现平台")
public class InspirationDiscoveryPlatformVO {

    Long platformId;
    String platformKey;
    String platformName;
    String platformType;
    List<String> subscriptionTypeKeys;
    String homeUrl;
    String logoSourceUrl;
    String logoStorageKey;
    Long channelCount;
    Long subscriberCount;
}
