package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 采集批次条目关系及热榜时序观测实体。
 */
@Data
@TableName(value = "tb_inspiration_item_observation", autoResultMap = true)
@Schema(name = "TbInspirationItemObservation", description = "灵感条目观测时间序列表")
public class TbInspirationItemObservation implements Serializable {

    // Java 序列化版本号。
    private static final long serialVersionUID = 1L;

    @TableField("f_observation_date")
    private LocalDate observationDate;

    @TableId(value = "f_id", type = IdType.ASSIGN_ID)
    private Long id;

    @TableField("f_workspace_id")
    private Long workspaceId;

    @TableField("f_collect_record_id")
    private Long collectRecordId;

    @TableField("f_channel_item_id")
    private Long channelItemId;

    @TableField("f_hotspot_item_id")
    private Long hotspotItemId;

    @TableField("f_captured_time")
    private LocalDateTime capturedTime;

    @TableField("f_hit_in_record")
    private Boolean hitInRecord;

    @TableField("f_rank_no")
    private Integer rankNo;

    @TableField("f_heat_rank_no")
    private Integer heatRankNo;

    @TableField("f_heat_source")
    private String heatSource;

    @TableField("f_raw_heat_text")
    private String rawHeatText;

    @TableField("f_raw_heat_value")
    private BigDecimal rawHeatValue;

    @TableField("f_heat_score")
    private BigDecimal heatScore;

    @TableField("f_channel_coverage_count")
    private Integer channelCoverageCount;

    @TableField("f_platform_coverage_count")
    private Integer platformCoverageCount;

    @TableField("f_trend_status")
    private String trendStatus;

    @TableField("f_observation_status")
    private String observationStatus;

    @TableField("f_observation_reason")
    private String observationReason;

    @TableField("f_miss_count")
    private Integer missCount;

    @TableField("f_heat_confidence")
    private BigDecimal heatConfidence;

    @TableField("f_heat_reason")
    private String heatReason;

    @TableField(value = "f_metric_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metricJson;

    @TableField("f_tracking_tier")
    private String trackingTier;

    @TableField("f_tracking_until")
    private LocalDateTime trackingUntil;

    @TableField("f_create_time")
    private LocalDateTime createTime;
}
