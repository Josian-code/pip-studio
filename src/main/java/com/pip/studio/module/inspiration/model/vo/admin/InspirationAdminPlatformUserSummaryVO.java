package com.pip.studio.module.inspiration.model.vo.admin;

import lombok.Builder;
import lombok.Value;

import java.time.LocalDateTime;

/**
 * 资讯选题后台平台用户统计摘要。
 */
@Value
@Builder
public class InspirationAdminPlatformUserSummaryVO {

    Long platformId;
    Long favoriteUserCount;
    Long favoriteWorkspaceCount;
    Long subscriptionCount;
    Long subscriptionWorkspaceCount;
    LocalDateTime asOfTime;
}
