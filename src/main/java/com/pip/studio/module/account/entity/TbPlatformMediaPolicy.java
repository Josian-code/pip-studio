package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 平台场景媒体策略；角色、规格、获取与处理边界均显式保存。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_media_policy", autoResultMap = true)
public class TbPlatformMediaPolicy extends BaseEntity {
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_rule_bundle_id") private Long ruleBundleId;
    @TableField("f_role") private String role;
    @TableField(value = "f_mime_types_json", typeHandler = PostgresJsonbTypeHandler.class) private String mimeTypesJson;
    @TableField(value = "f_container_types_json", typeHandler = PostgresJsonbTypeHandler.class) private String containerTypesJson;
    @TableField(value = "f_codecs_json", typeHandler = PostgresJsonbTypeHandler.class) private String codecsJson;
    @TableField("f_min_count") private Integer minCount;
    @TableField("f_max_count") private Integer maxCount;
    @TableField("f_max_bytes") private Long maxBytes;
    @TableField("f_min_width_px") private Integer minWidthPx;
    @TableField("f_max_width_px") private Integer maxWidthPx;
    @TableField("f_min_height_px") private Integer minHeightPx;
    @TableField("f_max_height_px") private Integer maxHeightPx;
    @TableField("f_min_duration_ms") private Long minDurationMs;
    @TableField("f_max_duration_ms") private Long maxDurationMs;
    @TableField("f_min_bitrate_kbps") private Integer minBitrateKbps;
    @TableField("f_max_bitrate_kbps") private Integer maxBitrateKbps;
    @TableField("f_acquisition_mode") private String acquisitionMode;
    @TableField(value = "f_processing_policy_json", typeHandler = PostgresJsonbTypeHandler.class) private String processingPolicyJson;
    @TableField(value = "f_rights_policy_json", typeHandler = PostgresJsonbTypeHandler.class) private String rightsPolicyJson;
    @TableField("f_status") private String status;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_update_user_id") private Long updateUserId;
}
