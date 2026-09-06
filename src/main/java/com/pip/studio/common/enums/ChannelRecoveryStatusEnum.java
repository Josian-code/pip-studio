package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * 渠道采集故障处理阶段，与运营生命周期分离。
 */
@Getter
@RequiredArgsConstructor
public enum ChannelRecoveryStatusEnum {
    HEALTHY("healthy", "正常"),
    SELF_HEALING("self_healing", "自动自愈中"),
    PENDING_OPERATOR("pending_operator", "待运营修复"),
    REPAIRING("repairing", "修复中"),
    PENDING_IT("pending_it", "待 IT 处理"),
    OBSERVING("observing", "恢复观察中");

    private final String value;
    private final String desc;
}
