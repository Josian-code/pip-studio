package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题基础配置版本快照。
 */
@Value
@Builder
public class InspirationNewsConfigProfileDTO {

    Long profileId;

    String configType;

    String configVersion;

    String status;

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
