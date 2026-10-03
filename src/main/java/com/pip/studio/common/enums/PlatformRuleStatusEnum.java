package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 平台规则生命周期，结构校验通过不能直接成为生效规则。 */
@Getter
@RequiredArgsConstructor
public enum PlatformRuleStatusEnum {
    DRAFT("draft", "草稿"),
    VALIDATED("validated", "已完成验证"),
    IN_REVIEW("inReview", "审核中"),
    CANARY("canary", "灰度中"),
    ACTIVE("active", "已生效"),
    RETIRED("retired", "已退役");

    /** 数据库存储代码。 */
    private final String value;
    /** 中文状态说明。 */
    private final String desc;
}
