package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 自定义 RSS 校验和创建请求。
 */
@Data
@Schema(name = "InspirationCustomSubscriptionForm", description = "自定义 RSS 校验和创建请求")
@lombok.EqualsAndHashCode(callSuper = true)
public class InspirationCustomSubscriptionForm extends InspirationSubscriptionSettingsForm {

    @Schema(description = "公开 RSS/Atom URL")
    private String url;

    @Schema(description = "订阅名称，可为空")
    private String name;

    @Schema(description = "灵感类型：article、social、image、audio、video")
    private String inspirationType = "article";

}
