package com.pip.studio.module.account.model.vo;

import com.pip.studio.module.account.model.dto.SocialPlatformAlertDTO;

import java.time.LocalDateTime;

/** 后台平台告警摘要响应。 */
public record SocialPlatformAlertVO(
        String type,
        String level,
        long count,
        LocalDateTime latestAt,
        String action
) {
    public static SocialPlatformAlertVO from(SocialPlatformAlertDTO value) {
        return new SocialPlatformAlertVO(value.type(), value.level(), value.count(), value.latestAt(), value.action());
    }
}
