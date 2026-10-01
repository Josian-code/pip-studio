package com.pip.studio.module.account.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Builder;
import lombok.ToString;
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

    /** 当前凭据所属空间，不以账号创建人默认空间替代。 */
    Long workspaceId;

    /** 实际读取时的身份版本。 */
    Integer identityVersion;

    /** 实际读取时的授权版本，供 Token 缓存隔离使用。 */
    Integer authVersion;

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
    @JsonIgnore
    @ToString.Exclude
    String wechatSecret;

    /**
     * 微信作者署名。
     */
    String wechatAuthor;
}
