package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 资讯选题后台渠道详情查询。
 */
@Data
@Schema(name = "InspirationAdminChannelDetailForm", description = "资讯选题后台渠道详情查询")
public class InspirationAdminChannelDetailForm {

    @NotNull
    @Positive
    private Long channelId;
}
