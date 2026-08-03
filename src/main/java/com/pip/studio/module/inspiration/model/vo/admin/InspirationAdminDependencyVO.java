package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台运行依赖状态。
 */
@Value
@Builder
public class InspirationAdminDependencyVO {

    String dependencyKey;
    String dependencyName;
    Boolean enabled;
    String status;
    String affectedCapability;
    String fallbackCapability;
    String reasonCode;
    Long responseTimeMillis;
    String probeType;
    LocalDateTime checkedTime;
    LocalDateTime expiresTime;
}
