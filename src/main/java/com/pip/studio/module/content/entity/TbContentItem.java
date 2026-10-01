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

    @Schema(description = "作品创建时选定的原社交场景；历史与通用创作可空，不表示当前仍可交付")
    @TableField("f_creation_scene_key")
    private String creationSceneKey;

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

    @TableField("f_revision_schema_version") @Schema(description = "中立作品头格式版本；历史记录为空")
    private Integer revisionSchemaVersion;
    @TableField("f_brief_id") @Schema(description = "原明确创作草稿，不从激活账号推断")
    private Long briefId;
    @TableField("f_presentation_subtype") @Schema(description = "表现子型，不是平台键")
    private String presentationSubtype;
    @TableField("f_distribution_identity") @Schema(description = "分发身份，普通编辑和复制继承；不表示已完成重复检测")
    private Long distributionIdentity;
    @TableField("f_working_body_id") @Schema(description = "当前可编辑工作副本 ID，冻结后为空")
    private Long workingBodyId;
    @TableField("f_frozen_body_id") @Schema(description = "最近冻结的正文 ID，继续编辑不改变原正文")
    private Long frozenBodyId;
    @TableField("f_next_version_no") @Schema(description = "下一正文业务版本号，在作品头行锁内分配")
    private Integer nextVersionNo;
    @TableField("f_creation_request_id") @Schema(description = "原操作者范围的永久创建请求键")
    private String creationRequestId;
    @TableField("f_creation_request_hash") @Schema(description = "首次创建或复制请求摘要，不随编辑变化")
    private String creationRequestHash;
}
