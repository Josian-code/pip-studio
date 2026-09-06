package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/** 检查记录必须与所属渠道一起查询。 */
@Data
public class InspirationAdminChannelRepairDetailForm {
    @NotNull
    @Positive
    private Long channelId;
    @NotNull
    @Positive
    private Long repairId;
}
