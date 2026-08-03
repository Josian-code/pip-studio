package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 资讯选题后台归一化热点来源查询。
 */
@Data
public class InspirationAdminHotspotSourceListForm {

    @NotNull
    @Positive
    private Long hotspotId;

    @Min(1)
    @Max(100)
    private Integer limit = 30;

    @Min(0)
    private Integer offset = 0;
}
