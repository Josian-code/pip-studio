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

    @TableField("f_workspace_id")
    private Long workspaceId;

    @TableField("f_target_type")
    private String targetType;

    @TableField("f_target_id")
    private Long targetId;

    @TableField("f_target_fingerprint")
    private String targetFingerprint;

    @TableField("f_industry_id")
    private Long industryId;

    @TableField("f_is_primary")
    private Boolean primary;

    @TableField("f_match_type")
    private String matchType;

    @TableField("f_confidence")
    private BigDecimal confidence;

    @TableField(value = "f_evidence_json", typeHandler = PostgresJsonbTypeHandler.class)
    private String evidenceJson;

    @TableField("f_classifier_version")
    private String classifierVersion;

    @TableField("f_industry_profile_id")
    private Long industryProfileId;

    @TableField("f_operator_user_id")
    private Long operatorUserId;

    @TableField("f_corrected_time")
    private LocalDateTime correctedTime;

    @TableField("f_correction_reason")
    private String correctionReason;
}
