package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 资讯选题后台渠道结构化采集配置说明。
 */
@Value
@Builder
public class InspirationAdminChannelConfigSchemaVO {

    Long channelId;
    String schemaVersion;
    String sourceKind;
    String collectMode;
    String entryType;
    List<InspirationAdminChannelConfigFieldVO> fields;
    Integer configuredFieldCount;
    List<String> advancedFieldKeys;
    Object templateSchema;
    Boolean sourceUrlConfigured;
    String sourceUrlSummary;
    String credentialStatus;
    Long templateChannelId;
    String templateVersion;
    Long creatorUserId;
    Boolean htmlToRss;
    LocalDateTime asOfTime;
}
