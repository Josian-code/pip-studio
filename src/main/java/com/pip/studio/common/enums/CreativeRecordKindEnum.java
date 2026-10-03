package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import com.pip.studio.common.code.Code;
import com.pip.studio.common.exception.BusinessException;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 最近保存目录的事实种类，不是创作方式或任务执行阶段。 */
@Getter
@RequiredArgsConstructor
public enum CreativeRecordKindEnum {
    WORK("work", "作品"),
    BRIEF("brief", "创作条件");

    /** 稳定查询值。 */
    @JsonValue
    private final String value;
    /** 用户可见名称。 */
    private final String desc;

    /** 只接受明确目录种类，不把未知值降级为任意全量查询。 */
    public static CreativeRecordKindEnum fromValue(String value) {
        for (var kind : values()) {
            if (kind.value.equals(value)) {
                return kind;
            }
        }
        throw new BusinessException(Code.PARAM_VERIFY_FAILED);
    }
}
