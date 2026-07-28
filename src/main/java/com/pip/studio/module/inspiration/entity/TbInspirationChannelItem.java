package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 渠道内去重后的灵感内容事实实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_inspiration_channel_item", autoResultMap = true)
@Schema(name = "TbInspirationChannelItem", description = "灵感渠道内容事实表")
public class TbInspirationChannelItem extends BaseEntity {

    @TableField("f_channel_id")
    private Long channelId;

    @TableField("f_workspace_id")
    private Long workspaceId;

    @TableField("f_channel_item_key")
    private String channelItemKey;

    @TableField("f_external_id")
    private String externalId;

    @TableField("f_title_fingerprint")
    private String titleFingerprint;

    @TableField("f_content_fingerprint")
    private String contentFingerprint;

    @TableField("f_title")
    private String title;

    @TableField("f_summary")
    private String summary;

    @TableField("f_content_format")
    private String contentFormat;

    @TableField("f_content_body")
    private String contentBody;

    @TableField("f_content_storage_key")
    private String contentStorageKey;

    @TableField("f_content_size_bytes")
    private Long contentSizeBytes;

    @TableField("f_author")
    private String author;

    @TableField("f_content_language")
    private String contentLanguage;

    @TableField("f_source_url")
    private String sourceUrl;

    @TableField("f_canonical_url")
    private String canonicalUrl;

    @TableField("f_canonical_url_hash")
    private String canonicalUrlHash;

    @TableField("f_cover_source_url")
    private String coverSourceUrl;

    @TableField("f_cover_storage_key")
    private String coverStorageKey;

    @TableField("f_media_schema_version")
    private String mediaSchemaVersion;

    @TableField(value = "f_media_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String mediaJson;

    @TableField("f_primary_media_hash")
    private String primaryMediaHash;

    @TableField("f_published_time")
    private LocalDateTime publishedTime;

    @TableField("f_source_updated_time")
    private LocalDateTime sourceUpdatedTime;

    @TableField("f_published_time_reliable")
    private Boolean publishedTimeReliable;

    @TableField("f_feed_time")
    private LocalDateTime feedTime;

    @TableField("f_current_rank_no")
    private Integer currentRankNo;

    @TableField("f_heat_available")
    private Boolean heatAvailable;

    @TableField("f_current_raw_heat_text")
    private String currentRawHeatText;

    @TableField("f_current_raw_heat_value")
    private BigDecimal currentRawHeatValue;

    @TableField("f_heat_score")
    private BigDecimal heatScore;

    @TableField(value = "f_metric_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metricJson;

    @TableField("f_compliance_status")
    private String complianceStatus;

    @TableField("f_compliance_reason")
    private String complianceReason;

    @TableField("f_rights_status")
    private String rightsStatus;

    @TableField("f_license_code")
    private String licenseCode;

    @TableField("f_attribution_text")
    private String attributionText;

    @TableField("f_first_seen_time")
    private LocalDateTime firstSeenTime;

    @TableField("f_last_seen_time")
    private LocalDateTime lastSeenTime;

    @TableField("f_content_changed_time")
    private LocalDateTime contentChangedTime;

    @TableField("f_presence_status")
    private String presenceStatus;

    @TableField("f_expire_time")
    private LocalDateTime expireTime;

    @TableField(value = "f_meta_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metaJson;
}
