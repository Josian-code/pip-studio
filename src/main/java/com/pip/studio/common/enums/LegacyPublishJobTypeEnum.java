package com.pip.studio.common.enums;

import java.util.Arrays;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 历史微信任务类型，仅用于盘点与受控停用，不作为新发布协议。 */
@Getter
@RequiredArgsConstructor
public enum LegacyPublishJobTypeEnum {
    ARTICLE("article_publish", "旧微信文章发送"),
    STICKER("sticker_publish", "旧微信贴图发送");

    /** 旧数据库任务值。 */
    private final String value;
    /** 中文名称。 */
    private final String desc;

    /** 是否为需要重新核对冻结与确认质量的旧发送任务。 */
    public static boolean contains(String value) {
        return Arrays.stream(values()).anyMatch(type -> type.value.equals(value));
    }
}
