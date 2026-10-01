package com.pip.studio.module.publish.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 追加式历史核对事实；不修改原包/草稿/回执，不删除已知效果证据。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_legacy_publish_resolution")
public class TbLegacyPublishResolution extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_record_kind") private String recordKind;
    @TableField("f_record_id") private Long recordId;
    @TableField("f_source_hash") private String sourceHash;
    @TableField("f_content_item_id") private Long contentItemId;
    @TableField("f_platform_account_id") private Long platformAccountId;
    @TableField("f_platform_key") private String platformKey;
    @TableField("f_revision_no") private Integer revisionNo;
    @TableField("f_previous_resolution_id") private Long previousResolutionId;
    @TableField("f_command_id") private Long commandId;
    @TableField("f_outcome") private String outcome;
    @TableField("f_evidence_source") private String evidenceSource;
    @TableField("f_evidence_reference") private String evidenceReference;
    @TableField("f_note") private String note;
    @TableField("f_source_snapshot_json") private String sourceSnapshotJson;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_update_user_id") private Long updateUserId;
}
