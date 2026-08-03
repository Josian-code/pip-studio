package com.pip.studio.module.inspiration.model.form.admin;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 资讯选题后台采集批次条目查询。
 */
@Data
public class InspirationAdminRunItemListForm {

    @NotNull
    @Positive
    private Long recordId;

    @Size(max = 255)
    private String keyword = "";

    private Boolean hitInRecord;

    @Min(1)
    @Max(100)
    private Integer limit = 30;

    @Min(0)
    private Integer offset = 0;
}
