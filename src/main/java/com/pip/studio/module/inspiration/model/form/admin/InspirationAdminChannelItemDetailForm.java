package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 资讯选题后台渠道内容详情查询。
 */
@Data
public class InspirationAdminChannelItemDetailForm {

    @NotNull
    @Positive
    private Long channelId;

    @NotNull
    @Positive
    private Long itemId;
}
