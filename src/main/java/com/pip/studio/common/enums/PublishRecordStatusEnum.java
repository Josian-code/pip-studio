package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 管理查询的交付事实投影；执行成功、草稿和受理均不代表公开发布。 */
@Getter
@RequiredArgsConstructor
public enum PublishRecordStatusEnum {
    PREPARED("prepared", "已准备"),
    PENDING("pending", "等待投递"),
    RUNNING("running", "投递中"),
    DRAFT_SAVED("draftSaved", "草稿已保存"),
    ACCEPTED("accepted", "平台已受理"),
    UNDER_REVIEW("underReview", "审核中"),
    PUBLIC("public", "已公开"),
    REJECTED("rejected", "审核未通过"),
    WITHDRAWN("withdrawn", "已撤回"),
    FAILED("failed", "投递失败"),
    UNKNOWN("unknown", "结果未知"),
    HANDOFF_READY("handoffReady", "接力材料已就绪"),
    HANDED_OFF("handedOff", "已交给客户端"),
    EXPORTED("exported", "材料已导出"),
    EFFECT_CONFIRMED("effectConfirmed", "已人工确认存在目标效果"),
    NO_EFFECT_CONFIRMED("noEffectConfirmed", "已人工确认没有目标效果"),
    CANCELED("canceled", "已取消"),
    NEEDS_ATTENTION("needsAttention", "交付证据需核对");

    /** 稳定查询协议值，不回写发布状态机。 */
    @JsonValue private final String value;
    /** 用户可见的事实含义。 */
    private final String desc;
}
