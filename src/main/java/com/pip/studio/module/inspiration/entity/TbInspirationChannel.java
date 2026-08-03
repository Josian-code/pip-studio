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
 * 热榜、RSS 订阅和参数模板共用的灵感渠道实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_inspiration_channel", autoResultMap = true)
@Schema(name = "TbInspirationChannel", description = "统一灵感渠道表")
public class TbInspirationChannel extends BaseEntity {

    @TableField("f_source_scope")
    private String sourceScope;

    @TableField("f_workspace_id")
    private Long workspaceId;

    @TableField("f_creator_user_id")
    private Long creatorUserId;

    @TableField("f_platform_id")
    private Long platformId;

    @TableField("f_channel_key")
    private String channelKey;

    @TableField("f_channel_name")
    private String channelName;

    @TableField("f_channel_description")
    private String channelDescription;

    @TableField("f_icon_source_url")
    private String iconSourceUrl;

    @TableField("f_icon_storage_key")
    private String iconStorageKey;

    @TableField("f_source_kind")
    private String sourceKind;

    @TableField("f_hotlist_enabled")
    private Boolean hotlistEnabled;

    @TableField("f_subscription_enabled")
    private Boolean subscriptionEnabled;

    @TableField("f_recommended_inspiration_type")
    private String recommendedInspirationType;

    @TableField("f_entry_type")
    private String entryType;

    @TableField("f_is_primary_hotlist")
    private Boolean primaryHotlist;

    @TableField("f_template_channel_id")
    private Long templateChannelId;

    @TableField("f_template_version")
    private String templateVersion;

    @TableField("f_instance_parameter_hash")
    private String instanceParameterHash;

    @TableField("f_region_override")
    private String regionOverride;

    @TableField("f_language_override")
    private String languageOverride;

    @TableField("f_timezone_override")
    private String timezoneOverride;

    @TableField("f_hotlist_catalog_visible")
    private Boolean hotlistCatalogVisible;

    @TableField("f_subscription_catalog_visible")
    private Boolean subscriptionCatalogVisible;

    @TableField("f_followable")
    private Boolean followable;

    @TableField("f_collect_policy")
    private String collectPolicy;

    @TableField("f_collect_mode")
    private String collectMode;

    @TableField("f_adapter_code")
    private String adapterCode;

    @TableField("f_auth_mode")
    private String authMode;

    @TableField("f_source_url")
    private String sourceUrl;

    @TableField("f_source_url_hash")
    private String sourceUrlHash;

    @TableField("f_home_url")
    private String homeUrl;

    @TableField(value = "f_template_schema_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String templateSchemaJson;

    @TableField("f_config_schema_version")
    private String configSchemaVersion;

    @TableField("f_config_status")
    private String configStatus;

    @TableField("f_config_hash")
    private String configHash;

    @TableField(value = "f_config_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String configJson;

    @TableField("f_credential_profile_key")
    private String credentialProfileKey;

    @TableField(value = "f_fetch_checkpoint_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String fetchCheckpointJson;

    @TableField("f_refresh_interval_seconds")
    private Integer refreshIntervalSeconds;

    @TableField("f_priority")
    private Integer priority;

    @TableField("f_lifecycle_status")
    private String lifecycleStatus;

    @TableField("f_compliance_status")
    private String complianceStatus;

    @TableField(value = "f_compliance_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String complianceJson;

    @TableField("f_last_collect_record_id")
    private Long lastCollectRecordId;

    @TableField("f_last_snapshot_collect_record_id")
    private Long lastSnapshotCollectRecordId;

    @TableField("f_next_collect_time")
    private LocalDateTime nextCollectTime;

    @TableField("f_manual_required")
    private Boolean manualRequired;

    @TableField("f_manual_required_reason")
    private String manualRequiredReason;

    @TableField("f_manual_required_time")
    private LocalDateTime manualRequiredTime;

    @TableField("f_heat_weight")
    private BigDecimal heatWeight;

    @TableField("f_sort_weight")
    private Integer sortWeight;

    @TableField(value = "f_meta_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metaJson;

    @TableField("f_operator_user_id")
    private Long operatorUserId;
}
