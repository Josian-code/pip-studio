package com.pip.studio.module.tool.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 工具目录场景表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_ai_tool_scene")
@Schema(name = "TbAiToolScene", description = "AI 工具目录场景表")
public class TbAiToolScene extends BaseEntity {

    @Schema(description = "工具来源：external/internal")
    @TableField("f_source")
    private String source;

    @Schema(description = "场景 Key")
    @TableField("f_scene_key")
    private String sceneKey;

    @Schema(description = "场景名称")
    @TableField("f_label")
    private String label;

    @Schema(description = "场景说明")
    @TableField("f_description")
    private String description;

    @Schema(description = "隐藏媒体类型 JSON")
    @TableField("f_media_types_json")
    private String mediaTypesJson;

    @Schema(description = "排序值")
    @TableField("f_sort_order")
    private Integer sortOrder;

    @Schema(description = "场景状态")
    @TableField("f_status")
    private String status;
}
