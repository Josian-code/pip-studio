package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import com.pip.studio.config.mybatis.handler.PostgresJsonbTypeHandler;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 平台动态字典快照；字典值失效不能静默映射为相似值。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName(value = "tb_platform_dictionary_snapshot", autoResultMap = true)
public class TbPlatformDictionarySnapshot extends BaseEntity {
    @TableField("f_platform_key") private String platformKey;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_dictionary_key") private String dictionaryKey;
    @TableField("f_external_version") private String externalVersion;
    @TableField("f_source") private String source;
    @TableField(value = "f_values_json", typeHandler = PostgresJsonbTypeHandler.class) private String valuesJson;
    @TableField("f_status") private String status;
    @TableField("f_fetched_at") private LocalDateTime fetchedAt;
    @TableField("f_expires_at") private LocalDateTime expiresAt;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_update_user_id") private Long updateUserId;
}
