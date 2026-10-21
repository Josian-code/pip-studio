package com.pip.studio.module.account.model.vo;

import com.pip.studio.common.enums.PublishCapabilityReasonEnum;
import com.pip.studio.module.account.model.dto.AccountConnectionOptionDTO;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 连接方案的无秘密展示；分页总数是场景证据数，界面按绑定归并。 */
public record AccountConnectionOptionVO(
        @Schema(description = "证据场景键") String sceneKey,
        @Schema(description = "场景目录显示名称，用于区分实际连接方案") String sceneName,
        @Schema(description = "生效规则 ID，十进制字符串；无规则为空") String ruleBundleId,
        @Schema(description = "生效规则摘要，无规则为空") String ruleHash,
        @Schema(description = "已部署连接策略") String connectionStrategyKey,
        @Schema(description = "可复用协议族，fixed 为空") String protocolKey,
        @Schema(description = "精确协议版本，fixed 为空") Integer protocolContractVersion,
        @Schema(description = "部署端点引用，不是地址") String endpointProfileKey,
        @Schema(description = "服务端连接身份摘要，fixed 为空") String bindingHash,
        @Schema(description = "此方案是否支持经确认配置 Secret") boolean manualSecretSupported,
        @Schema(description = "是否具备连接准备条件，不等于已连接或可发送") boolean available,
        @Schema(description = "沿现有能力原因枚举的阻断项") List<PublishCapabilityReasonEnum> blockers,
        @Schema(description = "该条已部署连接方式的产品描述；不可用方案为空") AccountConnectionProductDescriptionVO productDescription) {
    public static AccountConnectionOptionVO from(AccountConnectionOptionDTO value) {
        return new AccountConnectionOptionVO(value.sceneKey(), value.sceneName(), value.ruleBundleId() == null ? null : value.ruleBundleId().toString(), value.ruleHash(),
                value.connectionStrategyKey(), value.protocolKey(), value.protocolContractVersion(),
                value.endpointProfileKey(), value.bindingHash(), value.manualSecretSupported(), value.available(), value.blockers(),
                AccountConnectionProductDescriptionVO.from(value.productDescription()));
    }
}
