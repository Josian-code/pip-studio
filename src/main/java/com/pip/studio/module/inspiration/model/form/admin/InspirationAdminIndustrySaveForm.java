package com.pip.studio.module.inspiration.model.form.admin;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import lombok.Data;

import java.util.List;

/** 内容行业目录与词库编辑，不接受来源目录或内部分类标识。 */
@Data
public class InspirationAdminIndustrySaveForm {
    @Schema(description = "编辑行业 ID；新增为空")
    @Positive
    private Long industryId;
    @Schema(description = "读取时的并发标识；新增为空，不展示给运营")
    @Min(0)
    private Long expectedVersion;
    @Schema(description = "行业名称，最多 128 字")
    @NotBlank @Size(max = 128)
    private String name;
    @Schema(description = "行业说明，最多 1000 字")
    @NotNull @Size(max = 1000)
    private String description = "";
    @Schema(description = "启用后参与自动识别；停用不删除历史标签")
    @NotNull
    private Boolean enabled;
    @Schema(description = "是否在前台行业筛选和标签中显示；停用优先于显示")
    @NotNull
    private Boolean visible;
    @Schema(description = "前台排序，越小越靠前")
    @NotNull @Min(0) @Max(100000)
    private Integer sortOrder;
    @Schema(description = "规则分相同时的匹配优先级，越大越优先")
    @NotNull @Min(0) @Max(10000)
    private Integer matchPriority;
    @Schema(description = "包含关键词；单词最长 100 字，最多 500 个，按字面匹配")
    @NotNull @Size(max = 500)
    private List<@NotBlank @Size(max = 100) String> keywords = List.of();
    @Schema(description = "任意排除词命中时不归入本行业")
    @NotNull @Size(max = 500)
    private List<@NotBlank @Size(max = 100) String> excludedKeywords = List.of();
    @Schema(description = "不能独立触发分类的歧义词；必须属于包含关键词")
    @NotNull @Size(max = 500)
    private List<@NotBlank @Size(max = 100) String> ambiguousKeywords = List.of();
}
