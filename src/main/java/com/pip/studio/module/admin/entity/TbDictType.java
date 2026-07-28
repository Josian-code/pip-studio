package com.pip.studio.module.admin.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 字典类型表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_dict_type")
@Schema(name = "TbDictType", description = "字典类型表")
public class TbDictType extends BaseEntity {

    @TableField("f_dict_type_name")
    @Schema(description = "字典类型名称")
    private String dictTypeName;

    @TableField("f_dict_type_en_name")
    @Schema(description = "字典类型英文编码")
    private String dictTypeEnName;

    @TableField("f_dict_type_desc")
    @Schema(description = "字典类型说明")
    private String dictTypeDesc;
}
