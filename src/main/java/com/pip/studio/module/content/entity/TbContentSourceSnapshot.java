package com.pip.studio.module.content.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 一次来源读取成功提交的不可变证据；任务过程状态只保存在 Job。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_content_source_snapshot", autoResultMap = true)
public class TbContentSourceSnapshot extends BaseEntity {
    @TableField("f_workspace_id") @Schema(description = "所属空间")
    private Long workspaceId;
    @TableField("f_brief_id") @Schema(description = "来源草稿 ID")
    private Long briefId;
    @TableField("f_brief_version") @Schema(description = "来源草稿头 CAS 版本")
    private Long briefVersion;
    @TableField("f_job_id") @Schema(description = "产生证据的唯一后台任务")
    private Long jobId;
    @TableField("f_source_input_hash") @Schema(description = "规范化有序来源及读取器语义摘要")
    private String sourceInputHash;
    @TableField("f_snapshot_hash") @Schema(description = "不可变证据正文摘要")
    private String snapshotHash;
    @TableField("f_reader_version") @Schema(description = "实际读取器语义版本")
    private String readerVersion;
    @TableField(value = "f_snapshot_json", typeHandler = PostgresJsonbTypeHandler.class)
    @Schema(description = "有界来源证据，不可原位改写")
    private String snapshotJson;
    @TableField("f_create_user_id") @Schema(description = "原读取操作者")
    private Long createUserId;
}
