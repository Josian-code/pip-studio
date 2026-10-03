package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 平台场景样式模板；模板版本变化不原地改写已确认发布包。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_style_template", autoResultMap = true)
public class TbPlatformStyleTemplate extends BaseEntity {
    @TableField("f_platform_key") private String platformKey;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_content_type") private String contentType;
    @TableField("f_template_key") private String templateKey;
    @TableField("f_template_version") private Integer templateVersion;
    @TableField(value = "f_schema_json", typeHandler = PostgresJsonbTypeHandler.class) private String schemaJson;
    @TableField(value = "f_preview_json", typeHandler = PostgresJsonbTypeHandler.class) private String previewJson;
    @TableField("f_adapter_key") private String adapterKey;
    @TableField("f_min_adapter_version") private Integer minAdapterVersion;
    @TableField("f_max_adapter_version") private Integer maxAdapterVersion;
    @TableField("f_status") private String status;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_update_user_id") private Long updateUserId;
}
