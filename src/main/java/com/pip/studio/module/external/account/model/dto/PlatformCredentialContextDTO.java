package com.pip.studio.module.external.account.model.dto;

/**
 * 业务 Owner 提供的已复核凭据上下文，协议层只校验形状，不负责业务授权。
 *
 * @param workspaceId 数据所属空间
 * @param accountId 明确平台账号
 * @param identityVersion 账号身份版本
 * @param authVersion 账号授权版本；更换秘密或撤销时递增，不是存储密钥版本
 */
public record PlatformCredentialContextDTO(Long workspaceId, Long accountId, Integer identityVersion, Integer authVersion) {
    /** 确认缓存定位信息完整，不接受激活账号或单机默认空间兜底。 */
    public boolean isComplete() {
        return workspaceId != null && workspaceId > 0 && accountId != null && accountId > 0
                && identityVersion != null && identityVersion > 0 && authVersion != null && authVersion > 0;
    }
}
