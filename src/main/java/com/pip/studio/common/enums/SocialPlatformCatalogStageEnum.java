package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 发布平台目录阶段；阶段说明与 active/disabled 及三个运行开关独立。 */
@Getter
@RequiredArgsConstructor
public enum SocialPlatformCatalogStageEnum {
    PREPARING("preparing", "筹备中"),
    RECORDABLE("recordable", "可记录"),
    CONNECTABLE("connectable", "可连接"),
    DELIVERABLE("deliverable", "可交付");

    /** 数据库和接口使用的稳定值。 */
    @JsonValue
    private final String value;
    /** 后台显示名称。 */
    private final String desc;
}
