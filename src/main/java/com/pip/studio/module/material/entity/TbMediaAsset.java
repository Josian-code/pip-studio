package com.pip.studio.module.material.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 媒体资产表实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_media_asset")
@Schema(name = "TbMediaAsset", description = "媒体资产表")
public class TbMediaAsset extends BaseEntity {

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "内容资产 ID")
    @TableField("f_content_item_id")
    private Long contentItemId;

    @Schema(description = "平台账号 ID")
    @TableField("f_platform_account_id")
    private Long platformAccountId;

    @Schema(description = "资产类型")
    @TableField("f_asset_type")
    private String assetType;

    @Schema(description = "来源类型")
    @TableField("f_source_type")
    private String sourceType;

    @Schema(description = "存储类型")
    @TableField("f_storage_kind")
    private String storageKind;

    @Schema(description = "对象存储内部 Key，不作为业务文件路径")
    @TableField("f_storage_key")
    private String storageKey;

    @Schema(description = "文件名")
    @TableField("f_file_name")
    private String fileName;

    @Schema(description = "内容类型")
    @TableField("f_content_type")
    private String contentType;

    @Schema(description = "字节大小")
    @TableField("f_size_bytes")
    private Long sizeBytes;

    @Schema(description = "校验和")
    @TableField("f_checksum")
    private String checksum;

    @Schema(description = "是否为不可变创作资产；原对象与核心元数据不得覆盖或直接删除")
    @TableField("f_immutable")
    private Boolean immutable;

    @Schema(description = "当前空间和原操作者范围的永久图片上传请求键；旧素材为空")
    @TableField("f_ingest_request_id")
    private String ingestRequestId;

    @Schema(description = "原图片摘要、文件名、类型、大小和首帧尺寸的上传请求 SHA-256")
    @TableField("f_ingest_request_hash")
    private String ingestRequestHash;

    @Schema(description = "宽度")
    @TableField("f_width")
    private Integer width;

    @Schema(description = "高度")
    @TableField("f_height")
    private Integer height;

    @Schema(description = "生成提示词")
    @TableField("f_prompt")
    private String prompt;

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
}
