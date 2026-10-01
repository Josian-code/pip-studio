package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 可编辑创作意图头，冻结版本与最终作品不在本行中原地覆盖。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_creative_brief", autoResultMap = true)
public class TbCreativeBrief extends BaseEntity {
    @TableField("f_workspace_id") @Schema(description = "资产所属空间")
    private Long workspaceId;
    @TableField("f_creation_request_id") @Schema(description = "创建请求幂等键，不随编辑改变")
    private String creationRequestId;
    @TableField("f_creation_request_hash") @Schema(description = "初次规范化请求摘要，不随编辑改变")
    private String creationRequestHash;
    @TableField("f_schema_version") @Schema(description = "输入结构版本")
    private Integer schemaVersion;
    @TableField("f_creation_mode") @Schema(description = "创作模式，用于查询索引")
    private String creationMode;
    @TableField("f_creation_method") @Schema(description = "创作方式，未选择可空")
    private String creationMethod;
    @TableField("f_content_type") @Schema(description = "目标内容形式，未选择可空")
    private String contentType;
    @TableField("f_platform_account_id") @Schema(description = "显式账号；通用模式为空")
    private Long platformAccountId;
    @TableField("f_source_snapshot_id") @Schema(description = "明确采用的来源证据 ID；来源列表变化时清除，不是生成授权")
    private Long sourceSnapshotId;
    @TableField("f_next_version_no") @Schema(description = "下一不可变输入业务版本号；在草稿行锁内分配")
    private Long nextVersionNo;
    @TableField("f_status") @Schema(description = "incomplete/ready/archived，服务端维护")
    private String status;
    @TableField(value = "f_input_json", typeHandler = PostgresJsonbTypeHandler.class)
    @Schema(description = "可编辑输入，不包含服务器授权或模型凭据")
    private String inputJson;
    @TableField(value = "f_account_profile_json", typeHandler = PostgresJsonbTypeHandler.class)
    @Schema(description = "本次明确采用的服务端画像快照，通用模式为 JSON null")
    private String accountProfileJson;
    @TableField("f_create_user_id") @Schema(description = "创建操作者，参与创建幂等边界")
    private Long createUserId;
    @TableField("f_update_user_id") @Schema(description = "最近编辑操作者")
    private Long updateUserId;
}
