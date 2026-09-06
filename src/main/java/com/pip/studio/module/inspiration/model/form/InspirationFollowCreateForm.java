package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 创建灵感关注请求。
 */
@Data
@Schema(name = "InspirationFollowCreateForm", description = "创建灵感关注请求")
@lombok.EqualsAndHashCode(callSuper = true)
public class InspirationFollowCreateForm extends InspirationSubscriptionSettingsForm {

    @Schema(description = "关注场景：hotlist、subscription")
    private String followScene;

    @Schema(description = "关注目标类型：platform、channel")
    private String targetType;

    @Schema(description = "平台或渠道 ID")
    private Long targetId;

    @Schema(description = "用户灵感类型：hotlist、article、social、image、video、audio")
    private String inspirationType;

    @Schema(description = "首次批量激活计划 ID；普通单条关注无需传入")
    private String activationPlanId;
}
