package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 发布 Owner 对已过期 Job 的本地恢复决策，不代表平台查询能力。 */
@Getter
@RequiredArgsConstructor
public enum PublishRecoveryDispositionEnum {
    REQUEUE_UNSTARTED("requeueUnstarted", "尚无尝试，允许恢复排队"),
    SUCCEEDED("succeeded", "沿用已记录成功"),
    FAILED("failed", "沿用确定性失败或停止未开始任务"),
    UNKNOWN("unknown", "外部结果未知，禁止重投");

    /** 持久化和跨模块协议值。 */
    private final String value;
    /** 决策中文说明。 */
    private final String desc;
}
