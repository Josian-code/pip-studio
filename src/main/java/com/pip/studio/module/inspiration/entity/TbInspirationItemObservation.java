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

    @Schema(description = "观测分区日期，与 captured_time 业务日期一致")
    @TableField("f_observation_date")
    private LocalDate observationDate;

    @Schema(description = "观测记录 ID")
    @TableId(value = "f_id", type = IdType.ASSIGN_ID)
    private Long id;

    @Schema(description = "Workspace 私有渠道观测所属 Workspace ID，系统渠道观测为空")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "采集记录 ID")
    @TableField("f_collect_record_id")
    private Long collectRecordId;

    @Schema(description = "渠道事实 ID")
    @TableField("f_channel_item_id")
    private Long channelItemId;

    @Schema(description = "归一化热点 ID，订阅内容为空")
    @TableField("f_hotspot_item_id")
    private Long hotspotItemId;

    @Schema(description = "实际采样时间")
    @TableField("f_captured_time")
    private LocalDateTime capturedTime;

    @Schema(description = "本次采集结果是否真实命中该条目")
    @TableField("f_hit_in_record")
    private Boolean hitInRecord;

    @Schema(description = "本次渠道内排名，订阅和掉榜补点为空")
    @TableField("f_rank_no")
    private Integer rankNo;

    @Schema(description = "该采样时刻按统一热度分计算的全网排名，0 表示无有效排名")
    @TableField("f_heat_rank_no")
    private Integer heatRankNo;

    @Schema(description = "热榜热度来源：observed、estimated、mixed、not_available；订阅为空")
    @TableField("f_heat_source")
    private String heatSource;

    @Schema(description = "本次原始热度文本")
    @TableField("f_raw_heat_text")
    private String rawHeatText;

    @Schema(description = "本次原始热度数值")
    @TableField("f_raw_heat_value")
    private BigDecimal rawHeatValue;

    @Schema(description = "本次 Heat V8 热度分快照，范围 0-100；订阅内容为空")
    @TableField("f_heat_score")
    private BigDecimal heatScore;

    @Schema(description = "本次归一化热点覆盖渠道数")
    @TableField("f_channel_coverage_count")
    private Integer channelCoverageCount;

    @Schema(description = "本次归一化热点覆盖平台数")
    @TableField("f_platform_coverage_count")
    private Integer platformCoverageCount;

    @Schema(description = "热榜趋势状态，订阅为空")
    @TableField("f_trend_status")
    private String trendStatus;

    @Schema(description = "热榜观测状态：observed、off_board、stale、expired、deleted、retracted；订阅为空")
    @TableField("f_observation_status")
    private String observationStatus;

    @Schema(description = "观测、缺失、掉榜或过期原因")
    @TableField("f_observation_reason")
    private String observationReason;

    @Schema(description = "连续未在成功采集结果中出现次数")
    @TableField("f_miss_count")
    private Integer missCount;

    @Schema(description = "热度可信度")
    @TableField("f_heat_confidence")
    private BigDecimal heatConfidence;

    @Schema(description = "热度计算依据")
    @TableField("f_heat_reason")
    private String heatReason;

    @Schema(description = "本条观测来源指标快照")
    @TableField(value = "f_metric_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metricJson;

    @Schema(description = "热榜掉榜跟踪层级：active、decay、archive；订阅为空")
    @TableField("f_tracking_tier")
    private String trackingTier;

    @Schema(description = "掉榜继续跟踪截止时间")
    @TableField("f_tracking_until")
    private LocalDateTime trackingUntil;

    @Schema(description = "创建时间")
    @TableField("f_create_time")
    private LocalDateTime createTime;
}
