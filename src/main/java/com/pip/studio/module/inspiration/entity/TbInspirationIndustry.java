package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 灵感行业字典和匹配规则实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_inspiration_industry", autoResultMap = true)
@Schema(name = "TbInspirationIndustry", description = "灵感行业字典表")
public class TbInspirationIndustry extends BaseEntity {

    @Schema(description = "分类作用域：source 表示平台和渠道的内容场景，content 表示渠道内容和归一化热点的主题行业")
    @TableField("f_classification_scope")
    private String classificationScope;

    @Schema(description = "行业稳定 key")
    @TableField("f_industry_key")
    private String industryKey;

    @Schema(description = "行业展示名称")
    @TableField("f_industry_name")
    private String industryName;

    @Schema(description = "父行业 ID")
    @TableField("f_parent_id")
    private Long parentId;

    @Schema(description = "行业层级路径 key")
    @TableField("f_path_key")
    private String pathKey;

    @Schema(description = "行业层级")
    @TableField("f_level")
    private Integer level;

    @Schema(description = "是否在前台可见")
    @TableField("f_visible")
    private Boolean visible;

    @Schema(description = "展示排序")
    @TableField("f_sort_weight")
    private Integer sortWeight;

    @Schema(description = "生命周期状态：active、disabled")
    @TableField("f_lifecycle_status")
    private String lifecycleStatus;

    @Schema(description = "正向关键词数组")
    @TableField(value = "f_keyword_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String keywordJson;

    @Schema(description = "排除关键词数组")
    @TableField(value = "f_negative_keyword_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String negativeKeywordJson;

    @Schema(description = "歧义词数组")
    @TableField(value = "f_ambiguous_terms_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String ambiguousTermsJson;

    @Schema(description = "行业匹配权重")
    @TableField("f_match_weight")
    private Integer matchWeight;

    @Schema(description = "行业说明")
    @TableField("f_description")
    private String description;

    @Schema(description = "低频扩展信息")
    @TableField(value = "f_meta_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metaJson;

    @Schema(description = "最近操作用户 ID")
    @TableField("f_operator_user_id")
    private Long operatorUserId;
}
