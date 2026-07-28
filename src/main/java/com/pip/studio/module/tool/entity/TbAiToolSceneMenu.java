package com.pip.studio.module.tool.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * AI 工具菜单和场景关系表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_ai_tool_scene_menu")
@Schema(name = "TbAiToolSceneMenu", description = "AI 工具菜单和场景关系表")
public class TbAiToolSceneMenu extends BaseEntity {

    @Schema(description = "工具来源：external/internal")
    @TableField("f_source")
    private String source;

    @Schema(description = "菜单 Key")
    @TableField("f_menu_key")
    private String menuKey;

    @Schema(description = "场景 Key")
    @TableField("f_scene_key")
    private String sceneKey;

    @Schema(description = "是否主挂载菜单")
    @TableField("f_primary_mount")
    private Boolean primaryMount;

    @Schema(description = "排序值")
    @TableField("f_sort_order")
    private Integer sortOrder;

    @Schema(description = "关系状态")
    @TableField("f_status")
    private String status;
}
