package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 存储维护与外部平台换密钥、刷新 Token 是不同动作。 */
@Getter
@RequiredArgsConstructor
public enum CredentialMaintenanceOperationEnum {
    MIGRATE("migrate", "历史明文加密迁移"),
    ROTATE("rotate", "存储加密密钥轮换");

    /** 稳定操作值。 */
    @JsonValue private final String value;
    /** 中文动作说明。 */
    private final String desc;
}
