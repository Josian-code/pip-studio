package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 单渠道检查修复记录的物理分页条件。 */
@Data
public class InspirationAdminChannelRepairListForm {
    @NotNull
    @Min(1)
    @Schema(description = "渠道 ID，包含管理员可管理的系统及用户渠道")
    private Long channelId;
    @Min(1)
    @Schema(description = "可选关联执行编号，用于刚提交操作后的精确查询")
    private Long jobId;
    @Min(1)
    @Max(100)
    @Schema(description = "每页数量，1 至 100")
    private Integer limit = 10;
    @Min(0)
    @Schema(description = "分页偏移量")
    private Integer offset = 0;
}
