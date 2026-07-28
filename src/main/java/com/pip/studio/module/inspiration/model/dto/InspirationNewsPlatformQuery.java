package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台平台聚合查询条件，用于按平台查看来源、采集、质量和风险摘要。
 */
@Value
@Builder
public class InspirationNewsPlatformQuery {

    String platformKey;

    String status;

    String region;

    String contentType;

    String collectMode;

    String collectionStatus;

    String keyword;

    Integer limit;

    Integer offset;

    LocalDateTime now;
}
