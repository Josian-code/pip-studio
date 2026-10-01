package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 只插入的完整创作输入版本，不用工作草稿或 Job JSON 代替。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_creative_brief_version", autoResultMap = true)
public class TbCreativeBriefVersion extends BaseEntity {
    @TableField("f_workspace_id") @Schema(description = "所属空间")
    private Long workspaceId;
    @TableField("f_brief_id") @Schema(description = "原草稿")
    private Long briefId;
    @TableField("f_version_no") @Schema(description = "在草稿头行锁内分配的业务版本号")
    private Long versionNo;
    @TableField("f_brief_head_version") @Schema(description = "冻结前的头 CAS")
    private Long briefHeadVersion;
    @TableField("f_request_id") @Schema(description = "原操作者范围的永久冻结请求键")
    private String requestId;
    @TableField("f_request_hash") @Schema(description = "原规范冻结请求摘要，重放不得改变")
    private String requestHash;
    @TableField("f_schema_version") @Schema(description = "输入格式版本")
    private Integer schemaVersion;
    @TableField("f_content_type") @Schema(description = "目标形式查询列")
    private String contentType;
    @TableField("f_platform_account_id") @Schema(description = "明确账号；通用模式为空")
    private Long platformAccountId;
    @TableField("f_source_snapshot_id") @Schema(description = "原来源证据引用；零来源可空")
    private Long sourceSnapshotId;
    @TableField("f_input_hash") @Schema(description = "原输入、来源、画像、规则、Prompt 和模型策略的摘要")
    private String inputHash;
    @TableField("f_input_json")
    @Schema(description = "原样 JSON 文本及步骤，按原文校验摘要，不包含密钥")
    private String inputJson;
    @TableField("f_create_user_id") @Schema(description = "原冻结操作者；不替代 Workspace")
    private Long createUserId;

    @Override
    public String toString() {
        return "TbCreativeBriefVersion[id=" + getId() + "]";
    }
}
