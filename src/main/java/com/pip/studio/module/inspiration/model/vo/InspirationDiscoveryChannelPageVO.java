package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * RSS 发现平台渠道分页。
 */
@Value
@Builder
@Schema(name = "InspirationDiscoveryChannelPageVO", description = "RSS 发现平台渠道分页")
public class InspirationDiscoveryChannelPageVO {

    Long platformId;
    String platformKey;
    String platformName;
    List<InspirationDiscoveryVO> items;
    Integer pageNo;
    Integer pageSize;
    Long total;
    Boolean hasMore;
}
