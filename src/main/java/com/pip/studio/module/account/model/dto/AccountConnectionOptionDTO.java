package com.pip.studio.module.account.model.dto;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.module.external.account.model.dto.AccountConnectionProductDescriptionDTO;
import java.util.List;

/** 一条物理分页场景的连接方案证据，不含账号凭据或实际端点地址。 */
public record AccountConnectionOptionDTO(String sceneKey, String sceneName, Long ruleBundleId, String ruleHash,
        String connectionStrategyKey, String protocolKey, Integer protocolContractVersion,
        String endpointProfileKey, String bindingHash, boolean manualSecretSupported,
        boolean available, List<PublishCapabilityReasonEnum> blockers, AccountConnectionProductDescriptionDTO productDescription) {
    public AccountConnectionOptionDTO { blockers = List.copyOf(blockers); }
}
