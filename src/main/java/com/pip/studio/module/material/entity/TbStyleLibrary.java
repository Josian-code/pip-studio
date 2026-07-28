package com.pip.studio.module.material.entity;

import com.pip.studio.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 风格库表实体，记录用户保存的排版风格入口。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_style_library")
@Schema(name = "TbStyleLibrary", description = "风格库表")
public class TbStyleLibrary extends BaseEntity {

    @Schema(description = "所属用户 ID")
    @TableField("f_owner_user_id")
    private Long ownerUserId;

    @Schema(description = "工作空间 ID")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "关联公众号账号 ID")
    @TableField("f_account_id")
    private Long accountId;

    @Schema(description = "风格名称")
    @TableField("f_name")
    private String name;

    @Schema(description = "来源类型")
    @TableField("f_source_type")
    private String sourceType;

    @Schema(description = "来源内容")
    @TableField("f_source_value")
    private String sourceValue;

    @Schema(description = "主题键")
    @TableField("f_theme_key")
    private String themeKey;

    @Schema(description = "风格状态")
    @TableField("f_status")
    private String status;

    @Schema(description = "备注")
    @TableField("f_notes")
    private String notes;

    @Schema(description = "学习主题 CSS")
    @TableField("f_theme_css")
    private String themeCss;

    @Schema(description = "学习模板骨架 HTML")
    @TableField("f_snapshot_html")
    private String snapshotHtml;
}
