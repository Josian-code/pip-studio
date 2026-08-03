package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 后台热点渠道查询条件，用于 admin 调用 inspiration 渠道管理能力。
 */
@Value
@Builder
public class HotspotChannelAdminQuery {

    Long channelId;

    String platformKey;

    String status;

    String region;

    String collectMode;

    /** hotlist、subscription 或 dual。 */
    String capability;

    /** system、workspace 或 user。 */
    String sourceScope;

    /** executable_channel 或参数模板类型。 */
    String entryType;

    /** 推荐灵感类型。 */
    String inspirationType;

    /** visible、hidden、hotlist_visible 或 subscription_visible。 */
    String catalogVisibility;

    /** true / false。 */
    String followable;

    String configStatus;

    String complianceStatus;

    /** true / false。 */
    String manualRequired;

    /** abnormal 或 normal。 */
    String issueStatus;

    String keyword;

    Integer limit;

    Integer offset;
}
