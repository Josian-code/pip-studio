package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 内容正文表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_content_body")
@Schema(name = "TbContentBody", description = "内容正文表")
public class TbContentBody extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "正文类型")
    @TableField("f_body_type")
    private String bodyType;

    @Schema(description = "内容格式")
    @TableField("f_content_format")
    private String contentFormat;

    @Schema(description = "正文标题")
    @TableField("f_title")
    private String title;

    @Schema(description = "正文摘要")
    @TableField("f_summary")
    private String summary;

    @Schema(description = "Markdown 正文")
    @TableField("f_markdown_content")
    private String markdownContent;

    @Schema(description = "HTML 正文")
    @TableField("f_html_content")
    private String htmlContent;

    @Schema(description = "贴图配文")
    @TableField("f_caption")
    private String caption;

    @Schema(description = "标签 JSON")
    @TableField("f_tags_json")
    private String tagsJson;

    @Schema(description = "规划 JSON")
    @TableField("f_plan_json")
    private String planJson;

    @Schema(description = "Payload JSON")
    @TableField("f_payload_json")
    private String payloadJson;

    @Schema(description = "正文版本号")
    @TableField("f_version_no")
    private Integer versionNo;

    @Schema(description = "记录状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "扩展元数据 JSON")
    @TableField("f_meta_json")
    private String metaJson;

    @Schema(description = "创建用户 ID")
    @TableField("f_create_user_id")
    private Long createUserId;

    @Schema(description = "更新用户 ID")
    @TableField("f_update_user_id")
    private Long updateUserId;

    @TableField("f_schema_version") @Schema(description = "中立正文封装版本，历史记录为空")
    private Integer schemaVersion;
    @TableField("f_body_hash") @Schema(description = "原样正文封装 SHA-256，不是跨作品精确指纹")
    private String bodyHash;
    @TableField("f_media_manifest_json") @Schema(description = "原样媒体清单；v1/v2 为空，v3 与正文图片证据完全一致")
    private String mediaManifestJson;
    @TableField("f_brief_version_id") @Schema(description = "生成时不可变 BriefVersion，手工稿可空")
    private Long briefVersionId;
    @TableField("f_base_body_id") @Schema(description = "原正文引用；候选指向生成时工作行，采用/复制指向原候选或冻结行")
    private Long baseBodyId;
    @TableField("f_frozen_from_item_version") @Schema(description = "首次冻结前的作品头 CAS；用于精确重放，不是当前头")
    private Long frozenFromItemVersion;
    @TableField("f_generation_job_id") @Schema(description = "仅原生成候选填写，空间内每个 Job 最多一个候选")
    private Long generationJobId;
    @TableField("f_generation_json") @Schema(description = "候选原输入/编辑基线/结构分析/核实事项原样 JSON，无 Prompt")
    private String generationJson;
    @TableField("f_generation_hash") @Schema(description = "原生成归因 JSON 的 UTF-8 SHA-256")
    private String generationHash;
}
