package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 灵感管理资讯选题基础配置快照。
 */
@Value
@Builder
@Schema(name = "AdminInspirationNewsSettingsVO", description = "灵感管理资讯选题基础配置快照")
public class AdminInspirationNewsSettingsVO {

    @Schema(description = "当前基础配置版本")
    String activeVersion;

    @Schema(description = "配置状态")
    String status;

    @Schema(description = "热度算法版本")
    String heatVersion;

    @Schema(description = "公共热点保留天数")
    Integer publicHotspotRetentionDays;

    @Schema(description = "单渠道默认 TopN")
    Integer sourceTopNDefault;

    @Schema(description = "配置生命周期说明")
    List<LifecycleAction> lifecycleActions;

    @Schema(description = "按配置类型拆分的配置区块")
    List<Section> sections;

    @Value
    @Builder
    @Schema(name = "AdminInspirationNewsSettingsLifecycleActionVO", description = "配置生命周期动作")
    public static class LifecycleAction {

        @Schema(description = "动作 key")
        String key;

        @Schema(description = "动作名称")
        String label;

        @Schema(description = "当前是否支持")
        Boolean enabled;

        @Schema(description = "说明")
        String description;
    }

    @Value
    @Builder
    @Schema(name = "AdminInspirationNewsSettingsSectionVO", description = "资讯选题基础配置区块")
    public static class Section {

        @Schema(description = "配置类型 key")
        String key;

        @Schema(description = "配置标题")
        String title;

        @Schema(description = "配置版本")
        String version;

        @Schema(description = "配置状态")
        String status;

        @Schema(description = "配置摘要")
        String summary;

        @Schema(description = "配置项")
        List<Entry> entries;

        @Schema(description = "原则或保护规则")
        List<String> principles;
    }

    @Value
    @Builder
    @Schema(name = "AdminInspirationNewsSettingsEntryVO", description = "资讯选题基础配置项")
    public static class Entry {

        @Schema(description = "配置项 key")
        String key;

        @Schema(description = "配置项名称")
        String label;

        @Schema(description = "配置项值")
        String value;

        @Schema(description = "配置项说明")
        String description;
    }
}
