package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Data;

/**
 * 资讯选题后台采集记录详情查询。
 */
@Data
public class InspirationAdminRecordDetailForm {

    @NotNull
    @Positive
    private Long recordId;
}
