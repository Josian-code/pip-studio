package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 占用不得通过软删除、超时或任务失败释放；释放仍保留原唯一键。 */
@Getter
@RequiredArgsConstructor
public enum PublishTargetClaimStatusEnum {
    RESERVED("reserved", "已确认占用"),
    EFFECT_RECORDED("effectRecorded", "已记录外部效果"),
    UNKNOWN("unknown", "外部结果待核实"),
    RELEASED("released", "已受控释放");

    /** 稳定持久化及协议值。 */
    @JsonValue private final String value;
    /** 中文名称。 */
    private final String desc;
}
