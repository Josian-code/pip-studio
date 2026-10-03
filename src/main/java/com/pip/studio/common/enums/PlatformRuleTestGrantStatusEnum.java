package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 规则受限联调资格生命周期；资格不等于真实验证结果或发布授权。 */
@Getter
@RequiredArgsConstructor
public enum PlatformRuleTestGrantStatusEnum {
    ISSUED("issued", "已签发"),
    REVOKED("revoked", "已撤销");

    /** 数据库存储代码。 */
    private final String value;
    /** 中文状态说明。 */
    private final String desc;
}
