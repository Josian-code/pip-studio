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

    /** 平台生命周期状态，不是渠道生命周期状态。 */
    String lifecycleStatus;

    String defaultRegion;

    String platformType;

    String collectMode;

    /** hotlist、subscription 或 dual。 */
    String capability;

    /** system、workspace 或 user。 */
    String sourceScope;

    /** visible 或 hidden。 */
    String catalogVisibility;

    /** abnormal 或 normal。 */
    String issueStatus;

    /** brand_logo、placeholder_logo、missing_logo 或 unavailable_logo。 */
    String logoStatus;

    String collectionStatus;

    String keyword;

    Integer limit;

    Integer offset;

    LocalDateTime now;
}
