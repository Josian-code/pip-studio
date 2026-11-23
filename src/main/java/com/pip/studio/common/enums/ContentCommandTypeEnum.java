package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 统一创作必须由 content Owner 冻结意图，通用 HTTP 创建入口不得代建。 */
@Getter
@RequiredArgsConstructor
public enum ContentCommandTypeEnum {
    CREATE_FROM_BRIEF("content.creation.generate", "根据冻结创作输入生成"),
    DELETE_RECORD("content.delete_creation_record", "删除最近创作对应的作品或草稿");

    /** 持久化动作标识。 */
    private final String value;
    /** 中文动作说明。 */
    private final String desc;

    /** 判断是否属于受控创作动作。 */
    public static boolean isOwnerAction(String value) {
        return CREATE_FROM_BRIEF.value.equals(value);
    }
}
