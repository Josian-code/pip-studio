package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.Map;

/**
 * 参数化 RSS 模板实例化并订阅请求。
 */
@Data
@Schema(name = "InspirationTemplateSubscriptionForm", description = "参数化 RSS 模板实例化并订阅请求")
@lombok.EqualsAndHashCode(callSuper = true)
public class InspirationTemplateSubscriptionForm extends InspirationSubscriptionSettingsForm {

    @Schema(description = "系统参数模板渠道 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long templateChannelId;

    @Schema(description = "用户灵感类型：article、social、image、video、audio", requiredMode = Schema.RequiredMode.REQUIRED)
    private String inspirationType;

    @Schema(description = "模板参数，key 必须来自模板 JSON Schema")
    private Map<String, String> parameters;
}
