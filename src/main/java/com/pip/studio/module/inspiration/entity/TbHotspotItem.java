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
 * 跨渠道归一化热点实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_hotspot_item", autoResultMap = true)
@Schema(name = "TbHotspotItem", description = "跨渠道归一化热点表")
public class TbHotspotItem extends BaseEntity {

    @Schema(description = "归一化热点 key")
    @TableField("f_hotspot_key")
    private String hotspotKey;

    @Schema(description = "热点去重指纹")
    @TableField("f_item_fingerprint")
    private String itemFingerprint;

    @Schema(description = "标题指纹")
    @TableField("f_title_fingerprint")
    private String titleFingerprint;

    @Schema(description = "热点标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "展示摘要")
    @TableField("f_summary")
    private String summary;

    @Schema(description = "主渠道条目 ID")
    @TableField("f_primary_channel_item_id")
    private Long primaryChannelItemId;

    @Schema(description = "参与归一化的渠道条目 ID 列表 JSON")
    @TableField(value = "f_source_channel_item_ids_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String sourceChannelItemIdsJson;

    @Schema(description = "当前统一热度分，范围 0-250")
    @TableField("f_heat_score")
    private BigDecimal heatScore;

    @Schema(description = "最近一次全网热度变化")
    @TableField("f_heat_change")
    private BigDecimal heatChange;

    @Schema(description = "当前统一热度分计算时间")
    @TableField("f_heat_score_time")
    private LocalDateTime heatScoreTime;

    @Schema(description = "覆盖渠道数")
    @TableField("f_channel_coverage_count")
    private Integer channelCoverageCount;

    @Schema(description = "覆盖平台数")
    @TableField("f_platform_coverage_count")
    private Integer platformCoverageCount;

    @Schema(description = "趋势状态")
    @TableField("f_trend_status")
    private String trendStatus;

    @Schema(description = "首次采集到的时间")
    @TableField("f_first_seen_time")
    private LocalDateTime firstSeenTime;

    @Schema(description = "最近采集到的时间")
    @TableField("f_last_seen_time")
    private LocalDateTime lastSeenTime;

    @Schema(description = "展示状态")
    @TableField("f_display_status")
    private String displayStatus;

    @Schema(description = "抑制展示原因")
    @TableField("f_suppression_reason")
    private String suppressionReason;

    @Schema(description = "合并证据 JSON")
    @TableField(value = "f_merge_evidence_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String mergeEvidenceJson;
}
