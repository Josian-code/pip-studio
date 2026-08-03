package com.pip.studio.module.inspiration.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 热点渠道状态视图。
 */
@Value
@Builder
@Schema(name = "HotspotChannelStatusVO", description = "热点渠道状态视图")
public class HotspotChannelStatusVO {

    @Schema(description = "渠道 ID")
    Long channelId;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "渠道名称")
    String channelName;

    @Schema(description = "渠道参考项目")
    List<String> channelProjectRefs;

    @Schema(description = "采集模式")
    String collectMode;

    @Schema(description = "平台 key")
    String platformKey;

    @Schema(description = "平台名称")
    String platformName;

    @Schema(description = "区域")
    String region;

    @Schema(description = "语言")
    String language;

    @Schema(description = "内容类型")
    String contentType;

    @Schema(description = "默认行业")
    String defaultIndustry;

    @Schema(description = "刷新间隔秒")
    Integer refreshIntervalSeconds;

    @Schema(description = "是否需要认证")
    Boolean authRequired;

    @Schema(description = "认证或反爬模式")
    String antiBotLevel;

    @Schema(description = "渠道状态")
    String status;

    @Schema(description = "合规风险")
    String licenseRisk;

    @Schema(description = "健康状态")
    String healthStatus;

    @Schema(description = "是否可采集")
    Boolean collectable;

    @Schema(description = "不可采集原因码")
    String collectBlockReasonCode;

    @Schema(description = "不可采集原因")
    String collectBlockReason;

    @Schema(description = "是否可在热榜目录发现")
    Boolean hotlistDiscoverable;

    @Schema(description = "热榜目录不可发现原因码")
    String hotlistDiscoverBlockReasonCode;

    @Schema(description = "是否可在订阅目录发现")
    Boolean subscriptionDiscoverable;

    @Schema(description = "订阅目录不可发现原因码")
    String subscriptionDiscoverBlockReasonCode;

    @Schema(description = "是否允许新增关注")
    Boolean followable;

    @Schema(description = "禁止新增关注原因码")
    String followBlockReasonCode;

    @Schema(description = "已有用户是否可读取历史事实")
    Boolean existingUserReadable;

    @Schema(description = "已有用户不可读原因码")
    String readBlockReasonCode;

    @Schema(description = "连续成功次数")
    Integer consecutiveSuccessCount;

    @Schema(description = "连续失败次数")
    Integer consecutiveFailureCount;

    @Schema(description = "最近成功时间")
    LocalDateTime lastSuccessTime;

    @Schema(description = "最近失败时间")
    LocalDateTime lastFailureTime;

    @Schema(description = "最近错误码")
    String lastErrorCode;

    @Schema(description = "最近错误信息")
    String lastErrorMessage;

    @Schema(description = "平均耗时毫秒")
    Long avgLatencyMillis;

    @Schema(description = "最近采集触发方式")
    String lastRunTriggerType;

    @Schema(description = "最近采集状态")
    String lastRunStatus;

    @Schema(description = "最近采集开始时间")
    LocalDateTime lastRunStartedTime;

    @Schema(description = "最近采集结束时间")
    LocalDateTime lastRunFinishedTime;

    @Schema(description = "最近采集抓取数量")
    Integer lastFetchedCount;

    @Schema(description = "最近采集新增数量")
    Integer lastInsertedCount;

    @Schema(description = "最近采集更新数量")
    Integer lastUpdatedCount;

    @Schema(description = "最近采集失败数量")
    Integer lastFailedCount;

    @Schema(description = "最近采集错误码")
    String lastRunErrorCode;

    @Schema(description = "最近采集错误信息")
    String lastRunErrorMessage;

    @Schema(description = "最近采集耗时毫秒")
    Long lastRunLatencyMillis;

    @Schema(description = "质量评分，0 到 100，分数越高越稳定")
    Integer qualityScore;

    @Schema(description = "质量等级")
    String qualityLevel;

    @Schema(description = "质量诊断原因")
    String qualityReason;
}
