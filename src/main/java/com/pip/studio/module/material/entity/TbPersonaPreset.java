package com.pip.studio.module.material.entity;

import com.pip.studio.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 写作人格预设表实体，承载写作人格展示和生成配置。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_persona_preset")
@Schema(name = "TbPersonaPreset", description = "写作人格预设表")
public class TbPersonaPreset extends BaseEntity {

    @Schema(description = "人格标识")
    @TableField("f_name")
    private String name;

    @Schema(description = "人格名称")
    @TableField("f_label")
    private String label;

    @Schema(description = "人格描述")
    @TableField("f_description")
    private String description;

    @Schema(description = "人格配置 JSON")
    @TableField("f_profile_json")
    private String profileJson;

    @Schema(description = "是否启用")
    @TableField("f_enabled")
    private Boolean enabled;

    @Schema(description = "是否内置")
    @TableField("f_built_in")
    private Boolean builtIn;

    @Schema(description = "排序值")
    @TableField("f_sort_order")
    private Integer sortOrder;
}
