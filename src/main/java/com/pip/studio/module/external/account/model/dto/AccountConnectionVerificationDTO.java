package com.pip.studio.module.external.account.model.dto;

import java.time.Instant;
import java.util.List;

/**
 * 供应商返回的连接证据；接口 Token 有效期与授权期限分离。
 *
 * @param verifiedIdentity 协议实际核实的稳定身份
 * @param verifiedAt 本次实际检查时间
 * @param credentialValidUntil 此次接口凭据截止时间，不代表 Secret 或授权的期限
 * @param authorizationVerified 是否另有证据证明授权和 scopes；仅取得 Token 时为 false
 * @param scopes 实际已核实的权限集，未知为 []
 * @param authorizationExpiresAt 实际授权期限，未知时为空
 */
public record AccountConnectionVerificationDTO(String verifiedIdentity, Instant verifiedAt,
        Instant credentialValidUntil, boolean authorizationVerified, List<String> scopes,
        Instant authorizationExpiresAt) {
    public AccountConnectionVerificationDTO {
        scopes = scopes == null ? List.of() : List.copyOf(scopes);
    }
}
