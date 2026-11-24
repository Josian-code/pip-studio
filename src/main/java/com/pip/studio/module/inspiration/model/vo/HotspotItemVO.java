package com.pip.studio.module.inspiration.model.vo;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 热点条目。
 */
@Value
@Builder(toBuilder = true)
@Schema(name = "HotspotItemVO", description = "热点条目")
public class HotspotItemVO {

    @Schema(description = "热点 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long id;

    @Schema(description = "当前卡片对应的渠道内容事实 ID")
    @JsonSerialize(using = ToStringSerializer.class)
    Long channelItemId;

    @Schema(description = "热点稳定 key")
    String hotspotKey;

    @Schema(description = "主渠道内稳定条目 key")
    String channelItemKey;

    @Builder.Default
    @Schema(description = "key 版本")
    String keyVersion = "v1";

    @Schema(description = "原始标题")
    String title;

    @Schema(description = "翻译标题")
    String translatedTitle;

    @Schema(description = "展示标题")
    String displayTitle;

    @Schema(description = "摘要")
    String summary;

    @Schema(description = "来源")
    String source;

    @Schema(description = "平台 key")
    String platformKey;

    @Schema(description = "平台名称")
    String platformName;

    @Schema(description = "平台 Logo 地址")
    String platformLogoUrl;

    @Schema(description = "主渠道 key")
    String channelKey;

    @Schema(description = "主渠道名称")
    String channelName;

    @Schema(description = "渠道区域")
    String region;

    @Schema(description = "语言")
    String language;

    @Schema(description = "内容类型")
    String contentType;

    @Schema(description = "渠道区域展示")
    String regionLabel;

    @Schema(description = "来源站点")
    String sourceHost;

    @Schema(description = "原文链接")
    String url;

    @Schema(description = "点击跳转链接")
    String clickUrl;

    @Schema(description = "移动端链接")
    String mobileUrl;

    @Schema(description = "图片链接")
    String imageUrl;

    @Schema(description = "标签")
    List<String> tags;

    @Builder.Default
    @Schema(description = "热点真实行业分类")
    List<HotspotDetailIndustryVO> industries = List.of();

    @Schema(description = "匹配标签")
    String fitLabel;

    @Schema(description = "当前统一热度分，全网事件范围 0-215")
    Double heatScore;

    @Schema(description = "原始热度文本")
    String rawHeatText;

    @Schema(description = "原始热度数值")
    Double rawHeatValue;

    @Schema(description = "来源内最新排名")
    Integer rankNo;

    @Schema(description = "按当前全网热度降序计算的全网排名")
    Integer heatRankNo;

    @Schema(description = "来源权重")
    Double sourceWeight;

    @Schema(description = "热度置信度")
    Double heatConfidence;

    @Schema(description = "热度解释")
    String heatReason;

    @Builder.Default
    @Schema(description = "热度计算版本")
    String heatVersion = "heat-v9";

    @Builder.Default
    @Schema(description = "平台渠道展开列表")
    List<PlatformChannel> platformChannels = List.of();

    @Schema(description = "热度依据")
    HeatEvidence heatEvidence;

    @Schema(description = "时间依据")
    TimeEvidence timeEvidence;

    @Schema(description = "封面依据")
    CoverEvidence coverEvidence;

    @Schema(description = "字段覆盖率")
    FieldCoverage fieldCoverage;

    @Builder.Default
    @Schema(description = "缓存状态")
    String cacheStatus = "";

    @Builder.Default
    @Schema(description = "是否部分结果")
    Boolean partial = false;

    @Schema(description = "1 小时热度变化")
    Double heatDelta1h;

    @Schema(description = "6 小时热度变化")
    Double heatDelta6h;

    @Schema(description = "24 小时热度变化")
    Double heatDelta24h;

    @Schema(description = "7 天热度变化")
    Double heatDelta7d;

    @Schema(description = "排名变化")
    Integer rankDelta;

    @Schema(description = "1 小时排名变化")
    Integer rankDelta1h;

    @Schema(description = "6 小时排名变化")
    Integer rankDelta6h;

    @Schema(description = "24 小时排名变化")
    Integer rankDelta24h;

    @Schema(description = "7 天排名变化")
    Integer rankDelta7d;

    @Schema(description = "趋势状态")
    String trendStatus;

    @Schema(description = "渠道覆盖数量")
    Integer channelCoverageCount;

    @Schema(description = "时间标签")
    String timeLabel;

    @Schema(description = "发布时间")
    String publishedAt;

    @Schema(description = "首次采集到的时间")
    String firstSeenAt;

    @Schema(description = "最近采集到的时间")
    String lastSeenAt;

    @Value
    @Builder
    @Schema(name = "HotspotPlatformChannelVO", description = "热点平台渠道")
    public static class PlatformChannel {
        @Schema(description = "平台 key")
        String platformKey;

        @Schema(description = "平台名称")
        String platformName;

        @Schema(description = "平台 Logo 地址")
        String platformLogoUrl;

        @Schema(description = "渠道 key")
        String channelKey;

        @Schema(description = "渠道名称")
        String channelName;

        @Schema(description = "榜单 key")
        String boardKey;

        @Schema(description = "渠道内排名")
        Integer rankNo;

        @Schema(description = "原始热度文本")
        String rawHeatText;

        @Schema(description = "原始热度数值")
        Double rawHeatValue;

        @Schema(description = "指标类型")
        String metricType;

        @Schema(description = "平台原始指标 JSON")
        String metricJson;

        @Schema(description = "发布时间")
        String publishedAt;

        @Schema(description = "封面 URL")
        String coverUrl;

        @Schema(description = "热度解释")
        String heatReason;
    }

    @Value
    @Builder
    @Schema(name = "HotspotHeatEvidenceVO", description = "热点热度依据")
    public static class HeatEvidence {
        @Schema(description = "来源内排名")
        Integer rankNo;

        @Schema(description = "原始热度文本")
        String rawHeatText;

        @Schema(description = "原始热度数值")
        Double rawHeatValue;

        @Schema(description = "指标类型")
        String metricType;

        @Schema(description = "指标单位")
        String metricUnit;

        @Schema(description = "平台原始指标 JSON")
        String metricJson;

        @Schema(description = "来源权重")
        Double sourceWeight;

        @Schema(description = "热度置信度")
        Double heatConfidence;

        @Schema(description = "热度解释")
        String heatReason;

        @Schema(description = "热度算法版本")
        String heatVersion;
    }

    @Value
    @Builder
    @Schema(name = "HotspotTimeEvidenceVO", description = "热点时间依据")
    public static class TimeEvidence {
        @Schema(description = "展示时间")
        String displayTime;

        @Schema(description = "展示时间来源")
        String displaySource;

        @Schema(description = "平台发布时间")
        String publishedAt;

        @Schema(description = "原始发布时间文本")
        String publishedAtRawText;

        @Schema(description = "发布时间精度")
        String publishedAtPrecision;

        @Schema(description = "发布时间置信度")
        Double publishedAtConfidence;

        @Schema(description = "榜单观测时间")
        String observedAt;

        @Schema(description = "系统采集时间")
        String capturedAt;
    }

    @Value
    @Builder
    @Schema(name = "HotspotCoverEvidenceVO", description = "热点封面依据")
    public static class CoverEvidence {
        @Schema(description = "封面 URL")
        String coverUrl;

        @Schema(description = "封面来源")
        String coverSource;

        @Schema(description = "封面置信度")
        Double coverConfidence;

        @Schema(description = "封面兜底原因")
        String coverFallbackReason;
    }

    @Value
    @Builder
    @Schema(name = "HotspotFieldCoverageVO", description = "热点字段覆盖率")
    public static class FieldCoverage {
        @Schema(description = "标题覆盖率")
        Integer titleCoverage;

        @Schema(description = "URL 覆盖率")
        Integer urlCoverage;

        @Schema(description = "封面覆盖率")
        Integer coverCoverage;

        @Schema(description = "发布时间覆盖率")
        Integer publishedAtCoverage;

        @Schema(description = "热度指标覆盖率")
        Integer metricCoverage;

        @Schema(description = "样本数量")
        Integer totalItems;
    }
}
