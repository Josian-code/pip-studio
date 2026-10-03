package com.pip.studio.common.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 只表达静态存储状态，不代表外部授权或发送资格。 */
@Getter
@RequiredArgsConstructor
public enum CredentialStorageStatusEnum {
    MISSING("missing", "未配置凭据"),
    LEGACY("legacy", "历史凭据待加密迁移"),
    ENCRYPTED("encrypted", "已加密且读取密钥已部署"),
    KEY_UNAVAILABLE("keyUnavailable", "读取密钥未部署"),
    UNAVAILABLE("unavailable", "凭据停用或存储绑定异常");

    /** 稳定状态值。 */
    private final String value;
    /** 中文状态说明。 */
    private final String desc;
}
