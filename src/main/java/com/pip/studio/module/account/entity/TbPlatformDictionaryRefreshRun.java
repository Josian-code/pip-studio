package com.pip.studio.module.account.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.pip.studio.common.entity.BaseEntity;
import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDateTime;

/** 平台动态字典刷新尝试；记录成功、失败和 Provider 不可用，不保存第三方原始响应。 */
@Data
@EqualsAndHashCode(callSuper = true)
@TableName("tb_platform_dictionary_refresh_run")
public class TbPlatformDictionaryRefreshRun extends BaseEntity {
    @TableField("f_request_id") private String requestId;
    @TableField("f_request_hash") private String requestHash;
    @TableField("f_platform_key") private String platformKey;
    @TableField("f_scene_key") private String sceneKey;
    @TableField("f_dictionary_key") private String dictionaryKey;
    @TableField("f_source") private String source;
    @TableField("f_previous_snapshot_id") private Long previousSnapshotId;
    @TableField("f_new_snapshot_id") private Long newSnapshotId;
    @TableField("f_status") private String status;
    @TableField("f_error_code") private String errorCode;
    @TableField("f_error_message") private String errorMessage;
    @TableField("f_started_at") private LocalDateTime startedAt;
    @TableField("f_finished_at") private LocalDateTime finishedAt;
    @TableField("f_create_user_id") private Long createUserId;
    @TableField("f_update_user_id") private Long updateUserId;
}
