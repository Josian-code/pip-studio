package com.pip.studio.module.inspiration.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 平台、渠道、渠道内容或归一化热点与分类字典的统一关系实体。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_inspiration_industry_relation", autoResultMap = true)
@Schema(name = "TbInspirationIndustryRelation", description = "灵感分类关系表")
public class TbInspirationIndustryRelation extends BaseEntity {

    @Schema(description = "Workspace 私有渠道或内容分类所属 Workspace ID，系统平台、系统渠道和公共热点分类为空")
    @TableField("f_workspace_id")
    private Long workspaceId;

    @Schema(description = "分类目标类型：platform、channel、channel_item、hotspot_item")
    @TableField("f_target_type")
    private String targetType;

    @Schema(description = "分类目标 ID")
    @TableField("f_target_id")
    private Long targetId;

    @Schema(description = "分类时使用的平台目录、渠道配置或内容指纹，用于判断分类证据是否过期")
    @TableField("f_target_fingerprint")
    private String targetFingerprint;

    @Schema(description = "分类字典 ID")
    @TableField("f_industry_id")
    private Long industryId;

    @Schema(description = "是否目标主分类")
    @TableField("f_is_primary")
    private Boolean primary;

    @Schema(description = "分类方式：official、feed、search、aggregate、keyword、model、manual、default")
    @TableField("f_match_type")
    private String matchType;

    @Schema(description = "分类置信度")
    @TableField("f_confidence")
    private BigDecimal confidence;

    @Schema(description = "官方页面、Feed 样本、搜索结果、模型解释、聚合过程和人工依据")
    @TableField(value = "f_evidence_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String evidenceJson;

    @Schema(description = "分类器、模型或聚合版本")
    @TableField("f_classifier_version")
    private String classifierVersion;

    @Schema(description = "不可变行业配置 profile ID，手工分类允许为空")
    @TableField("f_industry_profile_id")
    private Long industryProfileId;

    @Schema(description = "人工纠偏用户 ID")
    @TableField("f_operator_user_id")
    private Long operatorUserId;

    @Schema(description = "人工纠偏时间")
    @TableField("f_corrected_time")
    private LocalDateTime correctedTime;

    @Schema(description = "人工纠偏原因")
    @TableField("f_correction_reason")
    private String correctionReason;
}
