package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 后台热点渠道查询条件，用于 admin 调用 inspiration 渠道管理能力。
 */
@Value
@Builder
public class HotspotChannelAdminQuery {

    String platformKey;

    String status;

    String region;

    String collectMode;

    String keyword;

    Integer limit;

    Integer offset;
}
