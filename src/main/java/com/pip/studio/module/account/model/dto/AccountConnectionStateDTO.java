package com.pip.studio.module.account.model.dto;

import com.pip.studio.module.external.account.model.dto.AccountConnectionProductDescriptionDTO;
import java.time.LocalDateTime;

/**
 * 无秘密的连接状态；验证到接口凭据不代表具备发布权限。
 *
 * @param account 账号及授权事实
 * @param credential 存储状态
 * @param verifiedAt 最近凭据检查时间，UTC
 * @param credentialValidUntil 接口凭据证据截止时间，UTC，与授权期限分离
 * @param connectionSupported 是否已部署此账号的连接协议
 * @param manualSecretSupported 是否能使用受控手动 Secret 配置，未绑定策略时要求唯一
 * @param credentialCurrentlyValid 本地记录的凭据证据是否仍在期限内，不主动请求平台
 * @param providerRevocationSupported 是否已实现平台侧撤权；当前 AppID/Secret 协议为 false
 * @param productDescription 已部署当前方式的产品描述；未接入或绑定待核实为空
 */
public record AccountConnectionStateDTO(PlatformAccountIdentityDTO account, PlatformAccountCredentialStateDTO credential,
        LocalDateTime verifiedAt, LocalDateTime credentialValidUntil, boolean connectionSupported,
        boolean manualSecretSupported, boolean credentialCurrentlyValid, boolean providerRevocationSupported,
        boolean bindingSelectionRequired, AccountConnectionProductDescriptionDTO productDescription) {
    public AccountConnectionStateDTO(PlatformAccountIdentityDTO account, PlatformAccountCredentialStateDTO credential,
            LocalDateTime verifiedAt, LocalDateTime validUntil, boolean supported, boolean manualSecret,
            boolean valid, boolean providerRevocation) {
        this(account, credential, verifiedAt, validUntil, supported, manualSecret, valid, providerRevocation, false, null);
    }
}
