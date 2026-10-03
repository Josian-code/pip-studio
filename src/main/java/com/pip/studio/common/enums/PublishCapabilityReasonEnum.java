package com.pip.studio.common.enums;

import com.fasterxml.jackson.annotation.JsonValue;
import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 能力缺口的稳定代码；不同阶段分别计算，不用展示文案参与判断。 */
@Getter
@RequiredArgsConstructor
public enum PublishCapabilityReasonEnum {
    PERMISSION_MISSING("permissionMissing", "当前成员没有此操作权限"),
    CONTENT_TYPE_UNIMPLEMENTED("contentTypeUnimplemented", "此内容形式的生产能力尚未接入"),
    MODEL_CONFIGURATION_MISSING("modelConfigurationMissing", "当前形式尚无可用的生成模型配置"),
    MODEL_POLICY_DISABLED("modelPolicyDisabled", "当前形式的托管模型已停用"),
    MODEL_ENDPOINT_UNAVAILABLE("modelEndpointUnavailable", "托管模型端点或凭据尚未部署"),
    MODEL_ENDPOINT_CHANGED("modelEndpointChanged", "托管模型端点身份与策略绑定不一致"),
    MODEL_PROTOCOL_UNSUPPORTED("modelProtocolUnsupported", "当前模型协议、型号或规格尚未接入创作执行"),
    MODEL_PRICE_UNAVAILABLE("modelPriceUnavailable", "托管模型尚未登记可用的额度价格"),
    PLATFORM_UNREGISTERED("platformUnregistered", "该账号所属平台尚未进入发布目录"),
    PLATFORM_DISABLED("platformDisabled", "当前平台已停用"),
    PREPARATION_DISABLED("preparationDisabled", "平台尚未开放内容准备"),
    SUBMISSION_DISABLED("submissionDisabled", "平台尚未开放发送"),
    SCENE_DISABLED("sceneDisabled", "当前平台场景已停用"),
    RULE_MISSING("ruleMissing", "当前场景没有生效规则"),
    RULE_INVALID("ruleInvalid", "规则版本缺失、损坏或不属于当前场景"),
    RULE_INACTIVE("ruleInactive", "当前指向的规则未正式生效"),
    ADAPTER_MISSING("adapterMissing", "规则指定的适配器尚未部署"),
    ADAPTER_VERSION_INCOMPATIBLE("adapterVersionIncompatible", "适配器版本不在规则兼容范围内"),
    ADAPTER_COMBINATION_UNSUPPORTED("adapterCombinationUnsupported", "适配器不支持此平台与内容交付组合"),
    ADAPTER_RULE_UNSUPPORTED("adapterRuleUnsupported", "规则包含适配器未实现的字段、媒体或样式能力"),
    PLATFORM_RESOURCE_UNAVAILABLE("platformResourceUnavailable", "平台字段、媒体或样式资源未形成有效快照"),
    PROTOCOL_APPLICATION_UNAVAILABLE("protocolApplicationUnavailable", "平台协议依赖的接入应用尚未具备真实运行协议"),
    SYNTHETIC_PROJECTION_FAILED("syntheticProjectionFailed", "合成冻结作品未能通过当前平台投影与规则门禁"),
    PREPARATION_PIPELINE_UNIMPLEMENTED("preparationPipelineUnimplemented", "版本化平台准备链路尚未接入"),
    SUBMISSION_PIPELINE_UNIMPLEMENTED("submissionPipelineUnimplemented", "冻结发布包投递链路尚未接入"),
    WORKER_READINESS_UNVERIFIED("workerReadinessUnverified", "尚未核实兼容执行实例的可用容量"),
    CONNECTION_UNSUPPORTED("connectionUnsupported", "账号连接策略未部署或与场景不一致"),
    PROTOCOL_BINDING_INVALID("protocolBindingInvalid", "平台协议绑定与已部署能力不一致"),
    PROTOCOL_ENDPOINT_UNAVAILABLE("protocolEndpointUnavailable", "平台协议端点未部署、停用或版本不兼容"),
    CREDENTIAL_UNAVAILABLE("credentialUnavailable", "账号的加密凭据存储当前不可读"),
    AUTHORIZATION_UNVERIFIED("authorizationUnverified", "账号的平台接口授权尚未核实"),
    AUTHORIZATION_EXPIRED("authorizationExpired", "账号的平台授权证据已过期"),
    IDENTITY_UNVERIFIED("identityUnverified", "账号的实际平台身份尚未核实或记录不一致"),
    SCOPE_MISSING("scopeMissing", "账号缺少场景要求的授权范围"),
    CONTENT_REQUIRED("contentRequired", "请先完成并选择作品正文"),
    CONTENT_TYPE_MISMATCH("contentTypeMismatch", "作品形式与此交付场景不匹配"),
    CONTENT_VALIDATION_PENDING("contentValidationPending", "正文、媒体规格及归属尚待平台准备检查"),
    PACKAGE_CONFIRMATION_REQUIRED("packageConfirmationRequired", "尚需冻结发布包并由用户确认最终内容");

    /** 稳定缺口码。 */
    @JsonValue private final String value;
    /** 不含秘密的用户说明。 */
    private final String desc;
}
