package com.pip.studio.module.content.entity;

import com.pip.studio.common.entity.BaseEntity;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 文章版本快照表实体，承载文章正文历史版本。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_article_version")
@Schema(name = "TbArticleVersion", description = "文章版本快照表")
public class TbArticleVersion extends BaseEntity {

    @Schema(description = "所属文章 ID")
    @TableField("f_article_id")
    private Long articleId;

    @Schema(description = "版本号")
    @TableField("f_version_no")
    private Integer versionNo;

    @Schema(description = "Markdown 正文快照")
    @TableField("f_markdown_content")
    private String markdownContent;
}
