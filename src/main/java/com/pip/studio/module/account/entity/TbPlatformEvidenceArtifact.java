package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 受控联调原件的私有对象索引；不允许直接暴露对象 Key 或公开地址。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_evidence_artifact")
public class TbPlatformEvidenceArtifact extends BaseEntity {
    @TableField("f_workspace_id") private Long workspaceId;
    @TableField("f_storage_key") private String storageKey;
    @TableField("f_sha256") private String sha256;
    @TableField("f_size_bytes") private Long sizeBytes;
    @TableField("f_content_type") private String contentType;
    @TableField("f_request_id") private String requestId;
    @TableField("f_create_user_id") private Long createUserId;
}
