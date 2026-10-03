package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 模型本地配置选择结果，不代表供应商在线、预算足够或生成任务已就绪。 */
@Getter
@RequiredArgsConstructor
public enum ModelSelectionReasonEnum {
    CONFIGURED("configured", "模型本地配置完整"),
    DEFAULT_MISSING("defaultMissing", "尚未选择该角色的托管默认模型"),
    POLICY_DISABLED("policyDisabled", "托管模型已停用"),
    ENDPOINT_UNAVAILABLE("endpointUnavailable", "托管端点或凭据尚未部署"),
    ENDPOINT_CHANGED("endpointChanged", "托管端点身份与策略绑定不一致"),
    PRICE_UNAVAILABLE("priceUnavailable", "当前模型尚未登记可用的额度价格"),
    WORKSPACE_PROFILE_UNAVAILABLE("workspaceProfileUnavailable", "指定空间模型配置已失效或不完整"),
    PROTOCOL_UNSUPPORTED("protocolUnsupported", "模型协议、型号或规格尚未接入该创作执行器");

    /** 稳定协议值。 */
    @JsonValue private final String value;
    /** 中文说明。 */
    private final String desc;
}
