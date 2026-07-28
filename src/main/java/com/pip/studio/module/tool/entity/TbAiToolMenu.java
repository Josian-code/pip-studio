package com.pip.studio.module.tool.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 工具菜单表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_ai_tool_menu")
@Schema(name = "TbAiToolMenu", description = "AI 工具菜单表")
public class TbAiToolMenu extends BaseEntity {

    @Schema(description = "工具来源：external/internal")
    @TableField("f_source")
    private String source;

    @Schema(description = "菜单 Key")
    @TableField("f_menu_key")
    private String menuKey;

    @Schema(description = "菜单名称")
    @TableField("f_label")
    private String label;

    @Schema(description = "菜单说明")
    @TableField("f_description")
    private String description;

    @Schema(description = "前端图标 Key")
    @TableField("f_icon_key")
    private String iconKey;

    @Schema(description = "排序值")
    @TableField("f_sort_order")
    private Integer sortOrder;

    @Schema(description = "菜单状态")
    @TableField("f_status")
    private String status;
}
