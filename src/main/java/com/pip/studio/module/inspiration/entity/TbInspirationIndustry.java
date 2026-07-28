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

    @TableField("f_classification_scope")
    private String classificationScope;

    @TableField("f_industry_key")
    private String industryKey;

    @TableField("f_industry_name")
    private String industryName;

    @TableField("f_parent_id")
    private Long parentId;

    @TableField("f_path_key")
    private String pathKey;

    @TableField("f_level")
    private Integer level;

    @TableField("f_visible")
    private Boolean visible;

    @TableField("f_sort_weight")
    private Integer sortWeight;

    @TableField("f_lifecycle_status")
    private String lifecycleStatus;

    @TableField(value = "f_keyword_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String keywordJson;

    @TableField(value = "f_negative_keyword_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String negativeKeywordJson;

    @TableField(value = "f_ambiguous_terms_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String ambiguousTermsJson;

    @TableField("f_match_weight")
    private Integer matchWeight;

    @TableField("f_description")
    private String description;

    @TableField(value = "f_meta_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metaJson;

    @TableField("f_operator_user_id")
    private Long operatorUserId;
}
