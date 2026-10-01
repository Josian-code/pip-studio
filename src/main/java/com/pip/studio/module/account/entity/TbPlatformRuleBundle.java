package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 平台场景规则草稿及不可变生效版本。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_rule_bundle", autoResultMap = true)
public class TbPlatformRuleBundle extends BaseEntity {
    @TableField("f_scene_key") @Schema(description = "所属稳定场景")
    private String sceneKey;
    @TableField("f_version_no") @Schema(description = "场景内业务版本，与 CAS 版本不同")
    private Integer versionNo;
    @TableField("f_schema_version") @Schema(description = "规则结构版本")
    private Integer schemaVersion;
    @TableField("f_adapter_key") @Schema(description = "可复用连接器标识，不等于平台标识")
    private String adapterKey;
    @TableField("f_status") @Schema(description = "规则生命周期状态")
    private String status;
    @TableField(value = "f_rule_json", typeHandler = PostgresJsonbTypeHandler.class)
    @Schema(description = "经过结构校验的规则 JSON，不包含凭据")
    private String ruleJson;
    @TableField("f_rule_hash") @Schema(description = "规范化规则 SHA-256 摘要")
    private String ruleHash;
    @TableField("f_create_user_id") @Schema(description = "创建管理员")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "更新管理员")
    private Long updateUserId;
}
