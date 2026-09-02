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

    @Schema(description = "平台稳定唯一 key")
    @TableField("f_platform_key")
    private String platformKey;

    @Schema(description = "平台展示名称")
    @TableField("f_platform_name")
    private String platformName;

    @Schema(description = "平台类型：social、media、search、community、blog、organization、other")
    @TableField("f_platform_type")
    private String platformType;

    @Schema(description = "平台归属：domestic=国内平台，foreign=国外平台")
    @TableField("f_access_region")
    private String accessRegion;

    @Schema(description = "是否为 NSFW 平台；用于内容访问安全策略标记")
    @TableField("f_nsfw")
    private Boolean nsfw;

    @Schema(description = "平台主页地址")
    @TableField("f_home_url")
    private String homeUrl;

    @Schema(description = "平台 logo 展示地址，保存随系统发布的本地静态资源相对路径")
    @TableField("f_logo_source_url")
    private String logoSourceUrl;

    @Schema(description = "已归档 logo 的对象存储 key")
    @TableField("f_logo_storage_key")
    private String logoStorageKey;

    @Schema(description = "平台别名、旧名、英文名和参考项目名称数组")
    @TableField(value = "f_alias_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String aliasJson;

    @Schema(description = "平台是否在前台热榜和订阅平台目录中可见；仅控制入口，不改变渠道采集状态")
    @TableField("f_catalog_visible")
    private Boolean catalogVisible;

    @Schema(description = "平台热度权重，仅参与热度算法；默认 1，不得复用展示排序权重")
    @TableField("f_heat_weight")
    private BigDecimal heatWeight;

    @Schema(description = "平台展示排序权重")
    @TableField("f_sort_weight")
    private Integer sortWeight;

    @Schema(description = "机构类型和参考项目等低频扩展信息")
    @TableField(value = "f_meta_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String metaJson;

    @Schema(description = "最近操作用户 ID")
    @TableField("f_operator_user_id")
    private Long operatorUserId;
}
