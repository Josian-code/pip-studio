package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 管理后台热点渠道响应。
 */
@Value
@Builder
@Schema(name = "AdminHotspotChannelVO", description = "管理后台热点渠道响应")
public class AdminHotspotChannelVO {

    @Schema(description = "渠道 ID")
    Long channelId;

    @Schema(description = "渠道 key")
    String channelKey;

    @Schema(description = "渠道名称")
    String channelName;

    @Schema(description = "真实来源类型：rss、json、html、custom")
    String sourceKind;

    @Schema(description = "是否具备热榜能力")
    Boolean hotlistEnabled;

    @Schema(description = "是否具备订阅能力")
    Boolean subscriptionEnabled;

    @Schema(description = "渠道参考项目")
    List<String> channelProjectRefs;

    @Schema(description = "渠道参考项目 JSON")
    String channelProjectRefsJson;

    @Schema(description = "采集模式")
    String collectMode;

    @Schema(description = "认证模式")
    String authMode;

    @Schema(description = "调度优先级")
    Integer priority;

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

    @Schema(description = "渠道配置 profile 版本")
    String profileVersion;

    @Schema(description = "渠道 profile JSON")
    String profileJson;

    @Schema(description = "默认榜单 key")
    String boardKey;

    @Schema(description = "默认采集模式")
    String collectionMode;

    @Schema(description = "默认榜单时间窗")
    String timeWindow;

    @Schema(description = "采集介质")
    String mediaType;

    @Schema(description = "渠道榜单 TopN")
    Integer sourceTopN;

    @Schema(description = "渠道时区")
    String sourceTimezone;

    @Schema(description = "渠道目录状态")
    String catalogStatus;

    @Schema(description = "运行状态")
    String runtimeStatus;

    @Schema(description = "是否允许生产采集")
    Boolean collectionAllowed;

    @Schema(description = "robots 策略状态")
    String robotsPolicy;

    @Schema(description = "平台条款风险")
    String termsRisk;

    @Schema(description = "是否允许商业使用")
    Boolean commercialUseAllowed;

    @Schema(description = "是否被合规阻断")
    Boolean legalBlocked;

    @Schema(description = "允许采集模式 JSON")
    String allowedCollectionModesJson;

    @Schema(description = "运行预算 JSON")
    String runtimeBudgetJson;

    @Schema(description = "刷新间隔秒")
    Integer refreshIntervalSeconds;

    @Schema(description = "自适应刷新算法版本")
    String adaptiveRefreshAlgorithmVersion;

    @Schema(description = "最近一次刷新决策原因码")
    String refreshReasonCode;

    @Schema(description = "当前实际有效刷新间隔秒")
    Integer effectiveRefreshIntervalSeconds;

    @Schema(description = "上一次实际有效刷新间隔秒")
    Integer previousRefreshIntervalSeconds;

    @Schema(description = "内容变化间隔 EWMA 秒数")
    Long changeIntervalEwmaSeconds;

    @Schema(description = "连续未变化次数")
    Integer unchangedStreak;

    @Schema(description = "上游缓存提示秒数")
    Integer sourceHintSeconds;

    @Schema(description = "最近刷新决策时间")
    LocalDateTime refreshDecisionTime;

    @Schema(description = "下次允许采集时间")
    LocalDateTime nextCollectTime;

    @Schema(description = "当前数据陈旧秒数")
    Long dataStalenessSeconds;

    @Schema(description = "渠道最大建议陈旧秒数")
    Long maxStalenessSeconds;

    @Schema(description = "数据陈旧状态：fresh、stale、critical、no_data")
    String dataStalenessStatus;

    @Schema(description = "最近一次可用数据时间")
    LocalDateTime dataFreshnessTime;

    @Schema(description = "首次订阅激活状态")
    String activationStatus;

    @Schema(description = "是否需要管理员人工介入")
    Boolean manualRequired;

    @Schema(description = "人工介入原因")
    String manualRequiredReason;

    @Schema(description = "进入人工介入状态时间")
    LocalDateTime manualRequiredTime;

    @Schema(description = "最近采集记录 ID")
    Long lastCollectRecordId;

    @Schema(description = "最近失败采集是否存在未过期离线证据")
    Boolean failureEvidenceAvailable;

    @Schema(description = "失败证据内容类型")
    String failureEvidenceContentType;

    @Schema(description = "失败证据脱敏明文字节数")
    Long failureEvidenceSizeBytes;

    @Schema(description = "失败证据到期时间")
    LocalDateTime failureEvidenceExpiresTime;

    @Schema(description = "当前渠道是否允许管理员发起恢复采集")
    Boolean recoveryAvailable;

    @Schema(description = "管理员人工渠道权重，10 到 200，100 表示 1.00 倍")
    Integer manualWeight;

    @Schema(description = "是否需要认证")
    Boolean authRequired;

    @Schema(description = "反爬等级")
    String antiBotLevel;

    @Schema(description = "渠道状态")
    String status;

    @Schema(description = "许可证风险")
    String licenseRisk;

    @Schema(description = "健康状态")
    String healthStatus;

    @Schema(description = "渠道主页")
    String homeUrl;

    @Schema(description = "采集配置 JSON")
    String rawConfigJson;

    @Schema(description = "Feed 主解析器")
    String parserPrimaryEngine;

    @Schema(description = "Feed 失败回退解析器")
    String parserFallbackEngine;

    @Schema(description = "Feed 影子解析器")
    String parserShadowEngine;

    @Schema(description = "最近一次实际选中的 Feed 解析器")
    String parserSelectedEngine;

    @Schema(description = "最近一次实际选中的 Feed 解析器版本")
    String parserSelectedEngineVersion;

    @Schema(description = "最近一次是否尝试失败回退")
    Boolean parserFallbackAttempted;

    @Schema(description = "最近一次失败回退是否成功")
    Boolean parserFallbackSucceeded;

    @Schema(description = "最近一次是否执行影子解析")
    Boolean parserShadowAttempted;

    @Schema(description = "最近一次影子解析是否成功")
    Boolean parserShadowSucceeded;

    @Schema(description = "最近一次影子解析字段差异数量")
    Integer parserShadowDifferenceCount;

    @Schema(description = "最近一次影子解析严重差异数量")
    Integer parserShadowSevereDifferenceCount;

    @Schema(description = "影子候选解析器是否满足切换条件")
    Boolean parserCandidateReady;

    @Schema(description = "最近诊断是否建议回退")
    Boolean parserRollbackRecommended;

    @Schema(description = "最近一次 Feed 解析完整诊断 JSON")
    String parserDiagnosticJson;

    @Schema(description = "是否可进入 Java 采集队列")
    Boolean collectable;

    @Schema(description = "不可采集或后置攻关原因")
    String collectBlockReason;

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

    @Schema(description = "渠道质量评分，0 到 100，分数越高越稳定")
    Integer qualityScore;

    @Schema(description = "渠道质量等级")
    String qualityLevel;

    @Schema(description = "渠道质量诊断原因")
    String qualityReason;
}
