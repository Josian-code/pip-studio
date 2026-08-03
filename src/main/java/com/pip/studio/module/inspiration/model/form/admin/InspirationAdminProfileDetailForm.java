package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 资讯选题后台策略档案详情查询。
 */
@Data
public class InspirationAdminProfileDetailForm {

    @NotNull
    @Positive
    private Long profileId;
}
