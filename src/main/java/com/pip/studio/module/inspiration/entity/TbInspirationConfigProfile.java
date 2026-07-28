package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/**
 * 灵感热点规则配置版本实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_inspiration_config_profile", autoResultMap = true)
@Schema(name = "TbInspirationConfigProfile", description = "灵感热点规则配置版本表")
public class TbInspirationConfigProfile extends BaseEntity {

    @Schema(description = "配置类型")
    @TableField("f_config_type")
    private String configType;

    @Schema(description = "作用域类型")
    @TableField("f_scope_type")
    private String scopeType;

    @Schema(description = "作用域 key")
    @TableField("f_scope_key")
    private String scopeKey;

    @Schema(description = "配置版本号")
    @TableField("f_config_version")
    private String configVersion;

    @Schema(description = "配置 JSON schema 版本")
    @TableField("f_schema_version")
    private String schemaVersion;

    @Schema(description = "配置内容摘要")
    @TableField("f_config_hash")
    private String configHash;

    @Schema(description = "配置状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "配置标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "配置摘要")
    @TableField("f_summary")
    private String summary;

    @Schema(description = "配置 JSON")
    @TableField(value = "f_config_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String configJson;

    @Schema(description = "影响预览 JSON")
    @TableField(value = "f_impact_preview_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String impactPreviewJson;

    @Schema(description = "草稿基于的配置 ID")
    @TableField("f_base_config_id")
    private Long baseConfigId;

    @Schema(description = "发布前上一版配置 ID")
    @TableField("f_previous_config_id")
    private Long previousConfigId;

    @Schema(description = "变更原因")
    @TableField("f_change_reason")
    private String changeReason;

    @Schema(description = "发布时间")
    @TableField("f_published_time")
    private LocalDateTime publishedTime;

    @Schema(description = "归档时间")
    @TableField("f_archived_time")
    private LocalDateTime archivedTime;

    @Schema(description = "最近操作用户 ID")
    @TableField("f_operator_user_id")
    private Long operatorUserId;
}
