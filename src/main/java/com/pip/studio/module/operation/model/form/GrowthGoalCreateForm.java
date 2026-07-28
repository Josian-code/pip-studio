package com.pip.studio.module.operation.model.form;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 创建增长目标请求。
 */
@Data
@Schema(name = "GrowthGoalCreateForm", description = "创建增长目标请求")
public class GrowthGoalCreateForm {

    @NotNull
    @Schema(description = "工作空间 ID", requiredMode = Schema.RequiredMode.REQUIRED)
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    private Long platformAccountId;

    @NotBlank
    @Size(max = 64)
    @Schema(description = "目标类型", requiredMode = Schema.RequiredMode.REQUIRED)
    private String goalType;

    @NotBlank
    @Size(max = 255)
    @Schema(description = "目标标题", requiredMode = Schema.RequiredMode.REQUIRED)
    private String title;

    @Schema(description = "目标说明")
    private String description;

    @Size(max = 64)
    @Schema(description = "目标指标")
    private String targetMetric;

    @Schema(description = "目标值")
    private BigDecimal targetValue;

    @Schema(description = "当前值")
    private BigDecimal currentValue;

    @Schema(description = "开始日期")
    private LocalDate startDate;

    @Schema(description = "结束日期")
    private LocalDate endDate;

    @Schema(description = "扩展元数据 JSON 字符串，默认 {}")
    private String metaJson;
}
