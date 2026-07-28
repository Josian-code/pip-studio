package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 灵感管理资讯选题平台聚合响应。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsPlatformVO", description = "灵感管理资讯选题平台聚合响应")
public class AdminInspirationNewsPlatformVO {

    @Schema(description = "平台 key")
    String platformKey;

    @Schema(description = "平台名称")
    String platformName;

    @Schema(description = "区域")
    String region;

    @Schema(description = "语言")
    String language;

    @Schema(description = "资讯来源类型")
    String contentType;

    @Schema(description = "默认行业")
    String defaultIndustry;

    @Schema(description = "渠道 key 列表")
    List<String> channelKeys;

    @Schema(description = "采集模式列表")
    List<String> collectModes;

    @Schema(description = "渠道类型列表")
    List<String> channelTypes;

    @Schema(description = "默认行业列表")
    List<String> defaultIndustries;

    @Schema(description = "渠道总数")
    Integer channelCount;

    @Schema(description = "活跃渠道数")
    Integer activeChannelCount;

    @Schema(description = "暂停渠道数")
    Integer pausedChannelCount;

    @Schema(description = "受限渠道数")
    Integer restrictedChannelCount;

    @Schema(description = "需授权渠道数")
    Integer authRequiredChannelCount;

    @Schema(description = "停用渠道数")
    Integer disabledChannelCount;

    @Schema(description = "可采集渠道数")
    Integer collectableChannelCount;

    @Schema(description = "健康状态")
    String healthStatus;

    @Schema(description = "质量评分")
    Integer qualityScore;

    @Schema(description = "质量等级")
    String qualityLevel;

    @Schema(description = "质量原因")
    String qualityReason;

    @Schema(description = "采集状态")
    String collectionStatus;

    @Schema(description = "最近采集触发方式")
    String lastRunTriggerType;

    @Schema(description = "最近采集状态")
    String lastRunStatus;

    @Schema(description = "最近采集开始时间")
    LocalDateTime lastRunStartedTime;

    @Schema(description = "最近采集结束时间")
    LocalDateTime lastRunFinishedTime;

    @Schema(description = "下次到期采集时间")
    LocalDateTime nextCollectTime;

    @Schema(description = "24 小时抓取数量")
    Integer fetchedCount24h;

    @Schema(description = "24 小时新增数量")
    Integer insertedCount24h;

    @Schema(description = "24 小时更新数量")
    Integer updatedCount24h;

    @Schema(description = "24 小时失败数量")
    Integer failedCount24h;

    @Schema(description = "当前有效热点数量")
    Integer activeHotspotCount;

    @Schema(description = "封面覆盖率，0 到 100")
    Integer coverCoverageRate;

    @Schema(description = "发布时间覆盖率，0 到 100")
    Integer publishedAtCoverageRate;

    @Schema(description = "热度证据覆盖率，0 到 100")
    Integer heatEvidenceCoverageRate;

    @Schema(description = "是否存在排名证据")
    Boolean hasRankEvidence;

    @Schema(description = "是否存在原始指标证据")
    Boolean hasMetricEvidence;

    @Schema(description = "热度算法版本")
    String heatVersion;

    @Schema(description = "开放风险数")
    Integer openRiskCount;

    @Schema(description = "最高风险等级")
    String highestRiskLevel;

    @Schema(description = "最近错误码")
    String latestErrorCode;

    @Schema(description = "最近错误信息")
    String latestErrorMessage;
}
