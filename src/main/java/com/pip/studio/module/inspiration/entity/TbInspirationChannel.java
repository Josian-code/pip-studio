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

    @Schema(description = "来源归属：system 或 workspace")
    @TableField("f_source_scope")
    private String sourceScope;

    @Schema(description = "Workspace 自定义渠道所属 Workspace ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "Workspace 自定义渠道创建用户 ID")
    @TableField("f_creator_user_id")
    private Long creatorUserId;

    @Schema(description = "唯一所属平台 ID；系统热榜和系统订阅渠道必填，自定义且无法匹配平台时允许为空")
    @TableField("f_platform_id")
    private Long platformId;

    @Schema(description = "渠道稳定 key")
    @TableField("f_channel_key")
    private String channelKey;

    @Schema(description = "渠道展示名称")
    @TableField("f_channel_name")
    private String channelName;

    @Schema(description = "渠道简介、订阅发现说明或模板说明")
    @TableField("f_channel_description")
    private String channelDescription;

    @Schema(description = "渠道或 Feed 图标原始地址")
    @TableField("f_icon_source_url")
    private String iconSourceUrl;

    @Schema(description = "已归档渠道图标对象存储 key")
    @TableField("f_icon_storage_key")
    private String iconStorageKey;

    @Schema(description = "真实来源类型：rss、json、html、custom；与执行模式分离")
    @TableField("f_source_kind")
    private String sourceKind;

    @Schema(description = "是否进入热榜发现链路；热榜型 RSS 与其他热榜来源都使用该能力标记")
    @TableField("f_hotlist_enabled")
    private Boolean hotlistEnabled;

    @Schema(description = "是否进入订阅链路；source_kind=rss 可用，受控 Workspace 网页转 RSS 使用 source_kind=html 且 meta.htmlToRss=true")
    @TableField("f_subscription_enabled")
    private Boolean subscriptionEnabled;

    @Schema(description = "频道推荐灵感类型：article、social、image、video、audio；仅用于系统目录分类和订阅默认值，用户最终选择保存在关注表")
    @TableField("f_recommended_inspiration_type")
    private String recommendedInspirationType;

    @Schema(description = "目录类型：executable_channel、route_template、bridge_template、account_template")
    @TableField("f_entry_type")
    private String entryType;

    @Schema(description = "是否为平台主榜，每个平台最多一个")
    @TableField("f_is_primary_hotlist")
    private Boolean primaryHotlist;

    @Schema(description = "参数实例来源模板渠道 ID")
    @TableField("f_template_channel_id")
    private Long templateChannelId;

    @Schema(description = "模板或不可变网页转 RSS 配方版本，普通频道使用 none")
    @TableField("f_template_version")
    private String templateVersion;

    @Schema(description = "模板实例参数或网页转 RSS 配方身份 SHA-256")
    @TableField("f_instance_parameter_hash")
    private String instanceParameterHash;

    @Schema(description = "渠道区域标记；按渠道自身来源填写，不依赖平台默认值")
    @TableField("f_region_override")
    private String regionOverride;

    @Schema(description = "渠道语言标记；按渠道自身内容填写，不依赖平台默认值")
    @TableField("f_language_override")
    private String languageOverride;

    @Schema(description = "渠道 IANA 时区标记；按渠道自身时间语义填写，不依赖平台默认值")
    @TableField("f_timezone_override")
    private String timezoneOverride;

    @Schema(description = "是否在热榜平台和热榜渠道目录中可见；与热榜能力、采集状态分离")
    @TableField("f_hotlist_catalog_visible")
    private Boolean hotlistCatalogVisible;

    @Schema(description = "是否在订阅目录和订阅发现页可见")
    @TableField("f_subscription_catalog_visible")
    private Boolean subscriptionCatalogVisible;

    @Schema(description = "是否允许用户关注或订阅")
    @TableField("f_followable")
    private Boolean followable;

    @Schema(description = "采集策略：always、on_follow、manual")
    @TableField("f_collect_policy")
    private String collectPolicy;

    @Schema(description = "采集模式：rss、json、html、adapter")
    @TableField("f_collect_mode")
    private String collectMode;

    @Schema(description = "采集 adapter code")
    @TableField("f_adapter_code")
    private String adapterCode;

    @Schema(description = "认证模式：none、api_key、bearer_token、basic、cookie、preflight_cookie、manual_cookie、oauth2、custom")
    @TableField("f_auth_mode")
    private String authMode;

    @Schema(description = "最终规范采集地址")
    @TableField("f_source_url")
    private String sourceUrl;

    @Schema(description = "来源稳定身份 SHA-256；RSS 和网页转 RSS 都使用规范来源 URL")
    @TableField("f_source_url_hash")
    private String sourceUrlHash;

    @Schema(description = "用户打开的渠道主页")
    @TableField("f_home_url")
    private String homeUrl;

    @Schema(description = "参数模板 JSON schema")
    @TableField(value = "f_template_schema_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String templateSchemaJson;

    @Schema(description = "采集配置结构版本")
    @TableField("f_config_schema_version")
    private String configSchemaVersion;

    @Schema(description = "配置状态：ready、incomplete、invalid")
    @TableField("f_config_status")
    private String configStatus;

    @Schema(description = "影响采集结果的规范配置 SHA-256")
    @TableField("f_config_hash")
    private String configHash;

    @Schema(description = "请求、解析、分页和字段映射配置")
    @TableField(value = "f_config_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String configJson;

    @Schema(description = "凭据引用 key，不保存明文凭据")
    @TableField("f_credential_profile_key")
    private String credentialProfileKey;

    @Schema(description = "ETag、Last-Modified、cursor 和 commit SHA 等增量游标")
    @TableField(value = "f_fetch_checkpoint_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String fetchCheckpointJson;

    @Schema(description = "渠道采集间隔秒")
    @TableField("f_refresh_interval_seconds")
    private Integer refreshIntervalSeconds;

    @Schema(description = "调度优先级，值越小优先级越高")
    @TableField("f_priority")
    private Integer priority;

    @Schema(description = "生命周期状态：candidate、active、paused、restricted、disabled")
    @TableField("f_lifecycle_status")
    private String lifecycleStatus;

    @Schema(description = "合规状态：allowed、review、restricted、blocked")
    @TableField("f_compliance_status")
    private String complianceStatus;

    @Schema(description = "渠道合规摘要")
    @TableField(value = "f_compliance_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String complianceJson;

    @Schema(description = "最近一次采集尝试记录 ID")
    @TableField("f_last_collect_record_id")
    private Long lastCollectRecordId;

    @Schema(description = "最近一次可作为前台完整快照的采集记录 ID，成功空结果也允许推进")
    @TableField("f_last_snapshot_collect_record_id")
    private Long lastSnapshotCollectRecordId;

    @Schema(description = "下次允许调度的 UTC 时间，失败退避直接推进该字段")
    @TableField("f_next_collect_time")
    private LocalDateTime nextCollectTime;

    @Schema(description = "是否需要人工介入")
    @TableField("f_manual_required")
    private Boolean manualRequired;

    @Schema(description = "人工介入原因代码")
    @TableField("f_manual_required_reason")
    private String manualRequiredReason;

    @Schema(description = "进入人工介入状态的时间，未进入时为空")
    @TableField("f_manual_required_time")
    private LocalDateTime manualRequiredTime;

    @Schema(description = "采集恢复阶段，与运营生命周期独立")
    @TableField("f_recovery_status")
    private String recoveryStatus;

    @Schema(description = "本轮故障编号，恢复观察通过前不重置")
    @TableField("f_recovery_incident_id")
    private String recoveryIncidentId;

    @Schema(description = "本轮首次失败 UTC 时间")
    @TableField("f_recovery_started_time")
    private LocalDateTime recoveryStartedTime;

    @Schema(description = "本轮失败次数，包含首次失败，观察期复发继续累计")
    @TableField("f_recovery_failure_count")
    private Integer recoveryFailureCount;

    @Schema(description = "本轮最近一次受控修复 Job ID")
    @TableField("f_recovery_repair_job_id")
    private Long recoveryRepairJobId;

    @Schema(description = "最近一次修复采用的配置 Hash")
    @TableField("f_recovery_repair_config_hash")
    private String recoveryRepairConfigHash;

    @Schema(description = "渠道热度权重，承载榜单类型和渠道质量差异；默认 1，不得复用目录排序权重")
    @TableField("f_heat_weight")
    private BigDecimal heatWeight;

    @Schema(description = "目录展示排序")
    @TableField("f_sort_weight")
    private Integer sortWeight;

    @Schema(description = "参考项目、机构标签、customRss、htmlToRss 和配方版本等低频扩展信息")
    @TableField(value = "f_meta_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metaJson;

    @Schema(description = "最近操作用户 ID")
    @TableField("f_operator_user_id")
    private Long operatorUserId;
}
