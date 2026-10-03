package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 平台交付动作与成功能够证明的事实。 */
@Getter
@RequiredArgsConstructor
public enum PlatformDeliveryActionEnum {
    SAVE_DRAFT("saveDraft", "保存草稿", PlatformDeliveryModeEnum.SERVER_API, "draftSaved"),
    SUBMIT("submit", "提交平台", PlatformDeliveryModeEnum.SERVER_API, "accepted"),
    HANDOFF("handoff", "交给客户端", PlatformDeliveryModeEnum.CLIENT_HANDOFF, "handedOff"),
    EXPORT("export", "导出材料", PlatformDeliveryModeEnum.EXPORT, "exported");

    /** 动作协议值。 */
    @JsonValue private final String value;
    /** 动作中文说明。 */
    private final String desc;
    /** 对应的真实交付通道。 */
    private final PlatformDeliveryModeEnum deliveryMode;
    /** 该动作同步成功的事实含义；公开状态另由平台回执核实。 */
    private final String successMeaning;
}
