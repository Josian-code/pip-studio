package com.pip.studio.common.enums;

import java.util.Arrays;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 已实现且具有人工确认、额度账本和租约收尾的生成对；不把灵感任务冒充内容作品。 */
@Getter
@RequiredArgsConstructor
public enum BudgetedGenerationTypeEnum {
    ASSISTANT_CHAT("agent.assistant.chat", "平台助手", "agent.assistant.chat.generate"),
    ARTICLE("content.article.generate", "生成图文候选", "content.creation.generate"),
    IMAGE("content.image.generate", "生成图片候选", "content.creation.generate"),
    REPLICA_ANALYSIS("content.replica.analysis", "分析复刻创作方法", "content.replica.analysis.generate"),
    ARTICLE_EDIT("content.article.edit", "编辑图文选区", "content.article.edit.generate"),
    WORKBENCH_REVIEW("content.workbench.review", "检测与修订正文", "content.workbench.review.generate"),
    IMAGE_EDIT("content.image.edit", "创作单张图片候选", "content.image.edit.generate"),
    SUBSCRIPTION_EXPANSION("inspiration.subscription.expansion", "订阅灵感发散", "inspiration.subscription.expansion.generate"),
    HOTSPOT_EXPANSION("inspiration.hotspot.expansion.budgeted", "热点灵感发散", "inspiration.hotspot.expansion.budgeted.generate");

    /** 已实现的 Job 类型值。 */
    private final String value;
    /** 中文描述。 */
    private final String desc;
    /** 对应的 Owner Command 类型；Job 不得串用其他 Owner 的预算。 */
    private final String commandType;

    /** 是否属于预算生成任务。 */
    public static boolean isJob(String value) {
        return Arrays.stream(values()).anyMatch(type -> type.value.equals(value));
    }

    /** 是否属于预算生成 Owner 意图；通用 HTTP 创建和旧 MVP 扣费必须拒绝。 */
    public static boolean isCommand(String value) {
        return Arrays.stream(values()).anyMatch(type -> type.commandType.equals(value));
    }

    /** 由实际任务类型确定所需的原 Command；未知类型不接受。 */
    public static String commandForJob(String value) {
        return Arrays.stream(values()).filter(type -> type.value.equals(value))
                .map(BudgetedGenerationTypeEnum::getCommandType).findFirst().orElse(null);
    }

    /** 需要由灵感 Owner 完成候选与预算结算的发散任务。 */
    public static boolean isInspirationExpansionJob(String value) {
        return SUBSCRIPTION_EXPANSION.value.equals(value) || HOTSPOT_EXPANSION.value.equals(value);
    }
}
