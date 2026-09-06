package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 资讯选题后台渠道列表查询。
 */
@Data
@Schema(name = "InspirationAdminChannelListForm", description = "资讯选题后台渠道列表查询")
public class InspirationAdminChannelListForm {

    @Size(max = 128)
    private String platformKey = "";

    @Size(max = 32)
    private String status = "";

    @Size(max = 32)
    private String region = "";

    @Size(max = 32)
    private String collectMode = "";

    @Size(max = 32)
    private String capability = "";

    @Size(max = 32)
    private String sourceScope = "";

    @Size(max = 64)
    private String entryType = "";

    @Size(max = 32)
    private String inspirationType = "";

    @Size(max = 32)
    private String catalogVisibility = "";

    @Size(max = 8)
    private String followable = "";

    @Size(max = 32)
    private String configStatus = "";

    @Size(max = 32)
    private String complianceStatus = "";

    @Size(max = 8)
    private String manualRequired = "";

    @Size(max = 32)
    @Schema(description = "display_ 前缀按表格主运行状态筛选；无前缀保留原故障汇总查询")
    private String issueStatus = "";

    @Size(max = 255)
    private String keyword = "";

    @Min(1)
    @Max(100)
    private Integer limit = 30;

    @Min(0)
    private Integer offset = 0;
}
