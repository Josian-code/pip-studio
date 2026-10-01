package com.pip.studio.module.account.model.dto;

import com.pip.studio.common.enums.CredentialStorageStatusEnum;

/**
 * 旧微信流程的无秘密预检查投影，不代表新平台有效能力。
 *
 * @param platformAccountId 明确账号 ID
 * @param wechatAppId 已记录 AppID，不代表已验证身份
 * @param secretAvailable 存储绑定及读取密钥已就绪，不实际解密
 * @param storageStatus 存储状态，用于区分未填配置、旧格式和缺读取密钥
 */
public record PlatformAccountCredentialReadinessDTO(Long platformAccountId, String wechatAppId,
        boolean secretAvailable, String storageStatus) {
    /** 返回预检查缺口文案；配置齐全也不能替代实际授权与发布复核。 */
    public String secretBlocker() {
        if (secretAvailable) {
            return "";
        }
        if (CredentialStorageStatusEnum.LEGACY.getValue().equals(storageStatus)) {
            return "当前账号的历史凭据需要确认迁移为加密存储";
        }
        if (CredentialStorageStatusEnum.KEY_UNAVAILABLE.getValue().equals(storageStatus)) {
            return "当前账号的凭据读取密钥未部署，请联系管理员";
        }
        if (CredentialStorageStatusEnum.UNAVAILABLE.getValue().equals(storageStatus)) {
            return "当前账号的凭据已停用或存储绑定异常，请重新配置连接";
        }
        return "当前平台账号缺少 Secret";
    }
}
