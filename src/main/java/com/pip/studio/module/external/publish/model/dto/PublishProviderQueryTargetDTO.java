package com.pip.studio.module.external.publish.model.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.pip.studio.module.external.account.model.dto.PlatformProtocolCredentialDTO;

/** 已受理投稿的协议查询定位；外部客户端不得接受用户提供的任意地址。 */
public record PublishProviderQueryTargetDTO(
        Long workspaceId, Long attemptId, Long platformAccountId, String platformKey,
        String adapterKey, Integer adapterVersion, String externalRefId,
        @JsonIgnore PlatformProtocolTargetDTO protocolTarget, String bindingHash,
        String endpointProfileHash, Long credentialVersion,
        @JsonIgnore PlatformProtocolCredentialDTO credential) {
    /** 原目标扩展构造保持无秘密，configured 查询由 Owner 单独取得短生命周期凭据。 */
    public PublishProviderQueryTargetDTO(Long workspaceId, Long attemptId, Long platformAccountId, String platformKey,
            String adapterKey, Integer adapterVersion, String externalRefId, PlatformProtocolTargetDTO protocolTarget,
            String bindingHash, String endpointProfileHash, Long credentialVersion) {
        this(workspaceId, attemptId, platformAccountId, platformKey, adapterKey, adapterVersion, externalRefId,
                protocolTarget, bindingHash, endpointProfileHash, credentialVersion, null);
    }
    public PublishProviderQueryTargetDTO(Long workspaceId, Long attemptId, Long platformAccountId, String platformKey,
            String adapterKey, Integer adapterVersion, String externalRefId) {
        this(workspaceId, attemptId, platformAccountId, platformKey, adapterKey, adapterVersion, externalRefId,
                null, null, null, null, null);
    }

    @Override
    public String toString() {
        return "PublishProviderQueryTargetDTO[workspaceId=" + workspaceId + ", attemptId=" + attemptId
                + ", platformAccountId=" + platformAccountId + ", adapterKey=" + adapterKey + "]";
    }
}
