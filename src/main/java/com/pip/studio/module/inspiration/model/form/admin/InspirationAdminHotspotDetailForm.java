package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 资讯选题后台归一化热点详情查询。
 */
@Data
public class InspirationAdminHotspotDetailForm {

    @NotNull
    @Positive
    private Long hotspotId;
}
