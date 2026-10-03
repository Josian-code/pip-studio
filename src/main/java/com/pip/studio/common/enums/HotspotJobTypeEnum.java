package com.pip.studio.common.enums;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * 热点模块 Job 类型。统一 inspiration 提交、execution 调度、工作台展示和任务事实映射的任务类型词表。
 */
@Getter
public enum HotspotJobTypeEnum {

    /**
     * 全球热点刷新，也承载单渠道公开刷新。
     */
    GLOBAL_REFRESH(
            "hotspot_global_refresh",
            "全球热点刷新",
            "刷新全球热点渠道",
            "inspiration.hotspotChannelRefresh",
            "全球热点刷新结果",
            true,
            true,
            true
    ),
    /**
     * 热点个性化拓展生成。
     */
    EXPANSION_GENERATE(
            "hotspot_expansion_generate",
            "热点拓展生成",
            "热点拓展生成",
            "inspiration.hotspotExpansion",
            "热点拓展生成结果",
            true,
            true,
            false
    ),
    /** 订阅材料的临时方向生成，执行与额度归原确认任务。 */
    SUBSCRIPTION_EXPANSION(
            BudgetedGenerationTypeEnum.SUBSCRIPTION_EXPANSION.getValue(),
            "订阅灵感发散", "生成订阅灵感方向", "inspiration.subscriptionExpansion",
            "临时方向生成摘要", true, true, false
    ),
    /**
     * 灵感资讯后台批量治理。
     */
    ADMIN_BATCH_GOVERNANCE(
            "inspiration_admin_batch_governance",
            "灵感渠道批量治理",
            "执行灵感渠道批量治理",
            "inspiration.adminBatchGovernance",
            "灵感渠道批量治理结果",
            false,
            true,
            false
    ),
    /**
     * 用户按需触发的订阅原文补齐。
     */
    ORIGINAL_CONTENT_FETCH(
            "inspiration_original_content_fetch",
            "原文补齐",
            "补齐订阅原文",
            "inspiration.originalContent",
            "原文补齐结果",
            false,
            true,
            false
    ),
    /**
     * 用户 OPML 批量导入。
     */
    ADMIN_OPML_IMPORT(
            "inspiration_admin_opml_import", "系统渠道导入", "导入系统 RSS 渠道",
            "inspiration.adminOpmlImport", "渠道导入结果", false, true, false
    ),
    OPML_IMPORT(
            "inspiration_opml_import",
            "RSS 订阅导入",
            "导入 OPML 订阅",
            "inspiration.opmlImport",
            "OPML 导入结果",
            true,
            true,
            false
    );

    /**
     * Job 类型值，写入 tb_job.f_type。
     */
    private final String value;
    /**
     * 中文描述，用于工作台任务列表。
     */
    private final String desc;
    /**
     * 队列中心展示文案。
     */
    private final String queueLabel;
    /**
     * Job 产物来源类型。
     */
    private final String factSourceType;
    /**
     * Job 产物标题。
     */
    private final String factArtifactTitle;
    /**
     * 是否允许普通用户在工作台看到。
     */
    private final boolean userVisible;
    /**
     * 是否进入执行队列可调度类型。
     */
    private final boolean queueEnabled;
    /**
     * 是否属于热点刷新任务。
     */
    private final boolean refreshTask;

    HotspotJobTypeEnum(
            String value,
            String desc,
            String queueLabel,
            String factSourceType,
            String factArtifactTitle,
            boolean userVisible,
            boolean queueEnabled,
            boolean refreshTask
    ) {
        this.value = value;
        this.desc = desc;
        this.queueLabel = queueLabel;
        this.factSourceType = factSourceType;
        this.factArtifactTitle = factArtifactTitle;
        this.userVisible = userVisible;
        this.queueEnabled = queueEnabled;
        this.refreshTask = refreshTask;
    }

    /**
     * 按 Job 类型值查找枚举。
     *
     * @param value Job 类型值
     * @return 匹配到的热点 Job 类型
     */
    public static Optional<HotspotJobTypeEnum> fromValue(String value) {
        String text = clean(value);
        return Arrays.stream(values())
                .filter(item -> item.value.equals(text))
                .findFirst();
    }

    /**
     * 判断是否为热点模块 Job 类型。
     *
     * @param value Job 类型值
     * @return 是否热点 Job
     */
    public static boolean isHotspotJobType(String value) {
        return fromValue(value).isPresent();
    }

    /**
     * 判断是否为热点刷新任务。
     *
     * @param value Job 类型值
     * @return 是否热点刷新任务
     */
    public static boolean isRefreshTask(String value) {
        return fromValue(value)
                .map(HotspotJobTypeEnum::isRefreshTask)
                .orElse(false);
    }

    /**
     * 返回普通用户工作台可见的热点 Job 类型。
     *
     * @return Job 类型值列表
     */
    public static List<String> userVisibleValues() {
        return Arrays.stream(values())
                .filter(HotspotJobTypeEnum::isUserVisible)
                .map(HotspotJobTypeEnum::getValue)
                .toList();
    }

    /**
     * 返回执行队列可调度的热点 Job 类型。
     *
     * @return Job 类型值列表
     */
    public static List<String> queueValues() {
        return Arrays.stream(values())
                .filter(HotspotJobTypeEnum::isQueueEnabled)
                .map(HotspotJobTypeEnum::getValue)
                .toList();
    }

    /**
     * 返回热点 Job 类型展示文案；未知值原样返回。
     *
     * @param value Job 类型值
     * @return 展示文案
     */
    public static String descOrRaw(String value) {
        return fromValue(value)
                .map(HotspotJobTypeEnum::getDesc)
                .orElse(clean(value));
    }

    /**
     * 返回队列展示文案；未知值原样返回。
     *
     * @param value Job 类型值
     * @return 队列展示文案
     */
    public static String queueLabelOrRaw(String value) {
        return fromValue(value)
                .map(HotspotJobTypeEnum::getQueueLabel)
                .orElse(clean(value));
    }

    private static String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
