package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * 灵感平台主数据实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_inspiration_platform", autoResultMap = true)
@Schema(name = "TbInspirationPlatform", description = "灵感平台主数据表")
public class TbInspirationPlatform extends BaseEntity {

    @TableField("f_platform_key")
    private String platformKey;

    @TableField("f_platform_name")
    private String platformName;

    @TableField("f_platform_type")
    private String platformType;

    @TableField("f_default_region")
    private String defaultRegion;

    @TableField("f_default_language")
    private String defaultLanguage;

    @TableField("f_default_timezone")
    private String defaultTimezone;

    @TableField("f_home_url")
    private String homeUrl;

    @TableField("f_logo_source_url")
    private String logoSourceUrl;

    @TableField("f_logo_storage_key")
    private String logoStorageKey;

    @TableField(value = "f_alias_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String aliasJson;

    @TableField("f_catalog_visible")
    private Boolean catalogVisible;

    @TableField("f_lifecycle_status")
    private String lifecycleStatus;

    @TableField("f_heat_weight")
    private BigDecimal heatWeight;

    @TableField("f_sort_weight")
    private Integer sortWeight;

    @TableField(value = "f_meta_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metaJson;

    @TableField("f_operator_user_id")
    private Long operatorUserId;
}
