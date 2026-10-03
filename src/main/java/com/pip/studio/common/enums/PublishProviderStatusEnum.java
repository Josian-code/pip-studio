package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 平台已受理后的独立审核状态，不能由同步投稿回执推断。 */
@Getter
@RequiredArgsConstructor
public enum PublishProviderStatusEnum {
    UNDER_REVIEW("underReview", "审核中"),
    PUBLIC("public", "已公开"),
    REJECTED("rejected", "审核未通过"),
    WITHDRAWN("withdrawn", "已撤回");

    @JsonValue private final String value;
    private final String desc;
}
