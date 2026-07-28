package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * RSS 发现平台分页。
 */
@Value
@Builder
@Schema(name = "InspirationDiscoveryPlatformPageVO", description = "RSS 发现平台分页")
public class InspirationDiscoveryPlatformPageVO {

    List<InspirationDiscoveryPlatformVO> items;
    Integer pageNo;
    Integer pageSize;
    Long total;
    Boolean hasMore;
}
