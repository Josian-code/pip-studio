package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 资讯选题后台问题列表查询。
 */
@Data
@Schema(name = "InspirationAdminIssueListForm", description = "资讯选题后台问题列表查询")
public class InspirationAdminIssueListForm {

    @Size(max = 64)
    private String issueType = "";

    @Size(max = 255)
    private String keyword = "";

    @Min(1)
    @Max(100)
    private Integer limit = 30;

    @Min(0)
    private Integer offset = 0;
}
