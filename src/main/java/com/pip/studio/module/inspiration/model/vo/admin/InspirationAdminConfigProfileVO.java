package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台策略档案响应。
 */
@Value
@Builder
public class InspirationAdminConfigProfileVO {

    Long profileId;
    String configType;
    String configVersion;
    String status;
    String runtimeStatus;
    String runtimeStatusReason;
    String title;
    String summary;
    String configJson;
    String impactPreviewJson;
    String changeReason;
    LocalDateTime publishedTime;
    LocalDateTime archivedTime;
    Long operatorUserId;
    LocalDateTime createTime;
    LocalDateTime updateTime;
}
