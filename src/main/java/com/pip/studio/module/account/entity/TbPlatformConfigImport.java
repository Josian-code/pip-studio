package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 全局配置导入永久回执，不是第二份平台目录，不存租户/连接凭据。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_config_import", autoResultMap = true)
public class TbPlatformConfigImport extends BaseEntity {
    @TableField("f_create_user_id") @Schema(description = "原管理员 ID，幂等与查询范围")
    private Long createUserId;
    @TableField("f_request_id") @Schema(description = "原管理员范围永久幂等 UUID")
    private String requestId;
    @TableField("f_request_hash") @Schema(description = "原包/预览/接受缺口/原因的条件摘要")
    private String requestHash;
    @TableField("f_package_hash") @Schema(description = "规范清单 SHA-256")
    private String packageHash;
    @TableField("f_platform_key") @Schema(description = "导入目标真实平台")
    private String platformKey;
    @TableField("f_reason") @Schema(description = "导入原因，禁止秘密及私人原文")
    private String reason;
    @TableField(value = "f_package_json", typeHandler = PostgresJsonbTypeHandler.class)
    @Schema(description = "原规范包，仅用于追溯，不作为当前规则来源")
    private String packageJson;
    @TableField(value = "f_result_json", typeHandler = PostgresJsonbTypeHandler.class)
    @Schema(description = "提交回执；仅同事务占位期间为空，不允许提交半成品")
    private String resultJson;
}
