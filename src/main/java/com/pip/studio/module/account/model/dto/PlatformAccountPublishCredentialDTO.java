package com.pip.studio.module.account.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 平台账号发布凭据快照，仅供后端发布协议使用，禁止直接返回前端。
 */
@Value
@Builder
public class PlatformAccountPublishCredentialDTO {

    /**
     * 平台账号 ID。
     */
    Long platformAccountId;

    /**
     * 平台标识。
     */
    String platformKey;

    /**
     * 平台账号名称。
     */
    String accountName;

    /**
     * 微信 AppID。
     */
    String wechatAppId;

    /**
     * 微信 Secret 明文，仅在后端外部协议调用前短暂传递。
     */
    String wechatSecret;

    /**
     * 微信作者署名。
     */
    String wechatAuthor;
}
