package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.external.account.client.AccountConnectionClient;

/** 已注册客户端的无秘密目录；不声明未实现的OAuth、扫码或发送能力。 */
public record AccountConnectionStrategyVO(String key, String displayName, java.util.List<String> platformKeys,
        String identityMode, String protocolKey, int minProtocolContractVersion, int maxProtocolContractVersion,
        boolean supportsManualSecret, java.util.List<String> supportedOperations, AccountConnectionProductDescriptionVO productDescription) {
    public static AccountConnectionStrategyVO from(AccountConnectionClient client) {
        var description = client.productDescription();
        return new AccountConnectionStrategyVO(client.strategyKey(), description.displayName(),
                client.platformKeys().stream().sorted().toList(), client.identityMode().getValue(), client.protocolKey(),
                client.minProtocolContractVersion(), client.maxProtocolContractVersion(), client.supportsManualSecret(),
                description.supportedOperations().stream().map(operation -> operation.getValue()).toList(),
                AccountConnectionProductDescriptionVO.from(description));
    }
}
