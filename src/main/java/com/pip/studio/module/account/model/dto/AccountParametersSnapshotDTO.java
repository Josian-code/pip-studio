package com.pip.studio.module.account.model.dto;

import java.util.Map;

/** 参数保存的不可变非秘密意图；不保存秘密的值或摘要。 */
public record AccountParametersSnapshotDTO(int schemaVersion, Long accountId, String platformKey,
        Long accountVersion, Integer identityVersion, Integer authVersion, Long credentialVersion,
        Long platformVersion, PlatformConnectionConfigSpecDTO.MethodDTO method, Map<String, String> values,
        String credentialType, boolean connectionSupported,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) Long connectionConfigVersion,
        @com.fasterxml.jackson.annotation.JsonInclude(com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL) String methodDefinitionHash) {
    public AccountParametersSnapshotDTO(int schemaVersion, Long accountId, String platformKey, Long accountVersion,
            Integer identityVersion, Integer authVersion, Long credentialVersion, Long platformVersion,
            PlatformConnectionConfigSpecDTO.MethodDTO method, Map<String, String> values, String credentialType,
            boolean connectionSupported) {
        this(schemaVersion, accountId, platformKey, accountVersion, identityVersion, authVersion, credentialVersion,
                platformVersion, method, values, credentialType, connectionSupported, null, null);
    }
}
