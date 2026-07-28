package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 内容资产表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_content_item")
@Schema(name = "TbContentItem", description = "内容资产表")
public class TbContentItem extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "内容类型")
    @TableField("f_content_type")
    private String contentType;

    @Schema(description = "内容标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "内容摘要")
    @TableField("f_summary")
    private String summary;

    @Schema(description = "内容状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "来源类型")
    @TableField("f_source_type")
    private String sourceType;

    @Schema(description = "来源 JSON")
    @TableField("f_source_json")
    private String sourceJson;

    @Schema(description = "最近 Job ID")
    @TableField("f_last_job_id")
    private Long lastJobId;

    @Schema(description = "扩展元数据 JSON")
    @TableField("f_meta_json")
    private String metaJson;

    @Schema(description = "创建用户 ID")
    @TableField("f_create_user_id")
    private Long createUserId;

    @Schema(description = "更新用户 ID")
    @TableField("f_update_user_id")
    private Long updateUserId;
}
