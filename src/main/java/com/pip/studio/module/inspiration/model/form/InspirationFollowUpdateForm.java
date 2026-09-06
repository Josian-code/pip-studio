package com.pip.studio.module.inspiration.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/**
 * 更新灵感关注菜单状态请求。
 */
@Data
@Schema(name = "InspirationFollowUpdateForm", description = "更新灵感关注菜单状态请求")
@lombok.EqualsAndHashCode(callSuper = true)
public class InspirationFollowUpdateForm extends InspirationSubscriptionSettingsForm {

    @Schema(description = "关注关系 ID")
    private Long followId;

    @Schema(description = "是否置顶")
    private Boolean pinned;

    @Schema(description = "排序权重")
    private Integer sortWeight;

    @Schema(description = "订阅灵感类型：article、social、image、video、audio")
    private String inspirationType;
}
