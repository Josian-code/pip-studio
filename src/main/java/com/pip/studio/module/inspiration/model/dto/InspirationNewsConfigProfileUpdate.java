package com.pip.studio.module.inspiration.model.dto;

import lombok.Builder;
import lombok.Value;

/**
 * 资讯选题基础配置草稿保存请求。
 */
@Value
@Builder
public class InspirationNewsConfigProfileUpdate {

    Long profileId;

    String configType;

    String configVersion;

    String title;

    String summary;

    String configJson;

    String changeReason;

    Long operatorUserId;
}
