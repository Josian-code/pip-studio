package com.pip.studio.module.admin.entity;

import com.pip.studio.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 系统配置表实体，记录工作台提醒关闭状态和运行配置。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_system_setting")
@Schema(name = "TbSystemSetting", description = "系统配置表")
public class TbSystemSetting extends BaseEntity {

    @Schema(description = "配置键")
    @TableField("f_setting_key")
    private String settingKey;

    @Schema(description = "配置值 JSON")
    @TableField("f_value_json")
    private String valueJson;
}
