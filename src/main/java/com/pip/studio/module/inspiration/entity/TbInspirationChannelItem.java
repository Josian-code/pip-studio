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

    @Schema(description = "所属渠道 ID")
    @TableField("f_channel_id")
    private Long channelId;

    @Schema(description = "Workspace 私有渠道事实所属 Workspace ID，系统渠道事实为空")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "渠道内稳定条目 key")
    @TableField("f_channel_item_key")
    private String channelItemKey;

    @Schema(description = "来源真实稳定条目 ID")
    @TableField("f_external_id")
    private String externalId;

    @Schema(description = "规范标题 SHA-256")
    @TableField("f_title_fingerprint")
    private String titleFingerprint;

    @Schema(description = "规范内容事实 SHA-256")
    @TableField("f_content_fingerprint")
    private String contentFingerprint;

    @Schema(description = "来源标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "来源摘要")
    @TableField("f_summary")
    private String summary;

    @Schema(description = "正文格式：none、text、html、markdown")
    @TableField("f_content_format")
    private String contentFormat;

    @Schema(description = "清洗后的 RSS 全文、社交正文或导入内容")
    @TableField("f_content_body")
    private String contentBody;

    @Schema(description = "大正文对象存储 key，与 content_body 二选一")
    @TableField("f_content_storage_key")
    private String contentStorageKey;

    @Schema(description = "清洗后正文实际字节数")
    @TableField("f_content_size_bytes")
    private Long contentSizeBytes;

    @Schema(description = "作者或发布主体")
    @TableField("f_author")
    private String author;

    @Schema(description = "条目实际内容语言")
    @TableField("f_content_language")
    private String contentLanguage;

    @Schema(description = "来源返回的原始条目 URL")
    @TableField("f_source_url")
    private String sourceUrl;

    @Schema(description = "规范化稳定内容 URL")
    @TableField("f_canonical_url")
    private String canonicalUrl;

    @Schema(description = "规范 URL SHA-256")
    @TableField("f_canonical_url_hash")
    private String canonicalUrlHash;

    @Schema(description = "来源封面 URL")
    @TableField("f_cover_source_url")
    private String coverSourceUrl;

    @Schema(description = "已归档封面对象存储 key")
    @TableField("f_cover_storage_key")
    private String coverStorageKey;

    @Schema(description = "媒体 JSON 结构版本，当前统一为 inspiration-media-v2")
    @TableField("f_media_schema_version")
    private String mediaSchemaVersion;

    @Schema(description = "inspiration-media-v2 envelope，保存图片、视频、音频和附件的稳定来源事实")
    @TableField(value = "f_media_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String mediaJson;

    @Schema(description = "主媒体内容或稳定媒体地址摘要")
    @TableField("f_primary_media_hash")
    private String primaryMediaHash;

    @Schema(description = "来源发布时间，缺失时使用首次发现时间并标记不可靠")
    @TableField("f_published_time")
    private LocalDateTime publishedTime;

    @Schema(description = "来源明确提供的最近更新时间，未提供时为空")
    @TableField("f_source_updated_time")
    private LocalDateTime sourceUpdatedTime;

    @Schema(description = "发布时间是否由来源可靠提供")
    @TableField("f_published_time_reliable")
    private Boolean publishedTimeReliable;

    @Schema(description = "订阅稳定分页时间，创建后不得修改")
    @TableField("f_feed_time")
    private LocalDateTime feedTime;

    @Schema(description = "当前渠道内排名")
    @TableField("f_current_rank_no")
    private Integer currentRankNo;

    @Schema(description = "来源是否提供可计算热度")
    @TableField("f_heat_available")
    private Boolean heatAvailable;

    @Schema(description = "当前原始热度文本")
    @TableField("f_current_raw_heat_text")
    private String currentRawHeatText;

    @Schema(description = "当前原始热度数值")
    @TableField("f_current_raw_heat_value")
    private BigDecimal currentRawHeatValue;

    @Schema(description = "当前来源热度分，范围 0-80；Heat V8 按原始排名、平台/渠道权重和渠道级可信度计算，在榜期间不做时间衰减")
    @TableField("f_heat_score")
    private BigDecimal heatScore;

    @Schema(description = "当前点赞、评论、转发等来源指标")
    @TableField(value = "f_metric_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metricJson;

    @Schema(description = "内容合规状态")
    @TableField("f_compliance_status")
    private String complianceStatus;

    @Schema(description = "内容合规原因")
    @TableField("f_compliance_reason")
    private String complianceReason;

    @Schema(description = "内容权利状态")
    @TableField("f_rights_status")
    private String rightsStatus;

    @Schema(description = "来源许可证代码")
    @TableField("f_license_code")
    private String licenseCode;

    @Schema(description = "内容来源署名")
    @TableField("f_attribution_text")
    private String attributionText;

    @Schema(description = "首次采集时间")
    @TableField("f_first_seen_time")
    private LocalDateTime firstSeenTime;

    @Schema(description = "最近采集时间")
    @TableField("f_last_seen_time")
    private LocalDateTime lastSeenTime;

    @Schema(description = "规范内容事实最近一次真实变化时间，重复命中但内容未变时不推进")
    @TableField("f_content_changed_time")
    private LocalDateTime contentChangedTime;

    @Schema(description = "存在状态：active、off_board、stale、expired、suppressed、deleted、retracted")
    @TableField("f_presence_status")
    private String presenceStatus;

    @Schema(description = "统一 7 天滚动保留的过期时间")
    @TableField("f_expire_time")
    private LocalDateTime expireTime;

    @Schema(description = "低频扩展信息")
    @TableField(value = "f_meta_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metaJson;
}
