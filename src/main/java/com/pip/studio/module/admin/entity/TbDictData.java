package com.pip.studio.module.admin.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 字典数据表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_dict_data")
@Schema(name = "TbDictData", description = "字典数据表")
public class TbDictData extends BaseEntity {

    @TableField("f_dict_name")
    @Schema(description = "字典展示名称")
    private String dictName;

    @TableField("f_dict_value")
    @Schema(description = "字典值")
    private Integer dictValue;

    @TableField("f_dict_type_id")
    @Schema(description = "所属字典类型 ID")
    private Long dictTypeId;
}
