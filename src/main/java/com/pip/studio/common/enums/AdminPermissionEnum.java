package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 全局管理权限，不由 Workspace 角色或历史 admin 总角色隐式授予。 */
@Getter
@RequiredArgsConstructor
public enum AdminPermissionEnum {
    PERMISSION_MANAGE("admin.permission.manage", "维护他人的社交平台管理职责"),
    SOCIAL_PLATFORM_READ("socialPlatform.read", "查看平台配置与脱敏接入声明"),
    SOCIAL_PLATFORM_CONFIG_EDIT("socialPlatform.config.edit", "维护平台与规则草稿"),
    SOCIAL_PLATFORM_INTEGRATION_EDIT("socialPlatform.integration.edit", "维护接入应用与受控协议配置"),
    SOCIAL_PLATFORM_ACCOUNT_READ("socialPlatform.account.read", "跨空间查看账号资料、画像、脱敏连接及发布记录"),
    SOCIAL_PLATFORM_ACCOUNT_EDIT("socialPlatform.account.edit", "跨空间维护平台账号名称、头像与署名"),
    SOCIAL_PLATFORM_RESOURCE_EDIT("socialPlatform.resource.edit", "维护字段、媒体、字典与样式资源"),
    SOCIAL_PLATFORM_EVIDENCE_EDIT("socialPlatform.evidence.edit", "维护平台资料证据"),
    SOCIAL_PLATFORM_RULE_REVIEW("socialPlatform.rule.review", "评审平台规则"),
    SOCIAL_PLATFORM_RULE_ACTIVATE("socialPlatform.rule.activate", "发布和回滚平台规则"),
    SOCIAL_PLATFORM_EMERGENCY_DISABLE("socialPlatform.emergency.disable", "紧急停止平台能力");

    /** 稳定管理权限码，不作为租户权限使用。 */
    @JsonValue private final String value;
    /** 职责说明，声明不代表对应治理动作已经实现。 */
    private final String desc;

    /** 授权管理自身不允许通过在线委派接口传播，需独立受控初始化。 */
    public boolean isSocialPlatformDuty() {
        return switch (this) {
            case SOCIAL_PLATFORM_READ, SOCIAL_PLATFORM_CONFIG_EDIT, SOCIAL_PLATFORM_INTEGRATION_EDIT,
                    SOCIAL_PLATFORM_ACCOUNT_READ, SOCIAL_PLATFORM_ACCOUNT_EDIT,
                    SOCIAL_PLATFORM_RESOURCE_EDIT,
                    SOCIAL_PLATFORM_EVIDENCE_EDIT,
                    SOCIAL_PLATFORM_RULE_REVIEW, SOCIAL_PLATFORM_RULE_ACTIVATE, SOCIAL_PLATFORM_EMERGENCY_DISABLE -> true;
            case PERMISSION_MANAGE -> false;
        };
    }
}
