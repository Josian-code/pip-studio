package com.pip.studio.module.admin.model.vo;

import com.pip.studio.module.user.model.vo.UserSessionVO;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 管理后台首页聚合响应。
 */
@Value
@Builder
@Schema(name = "AdminPayloadVO", description = "管理后台首页聚合响应")
public class AdminPayloadVO {

    Boolean ok;
    UserSessionVO session;
    AdminMetricsVO metrics;
    AdminQueueStatsVO queueStats;
    AdminQueueSettingsVO queueSettings;
    AdminHotspotSettingsVO hotspotSettings;
    List<AdminChannelVO> channels;
    List<AdminUserVO> users;
    List<AdminTaskVO> tasks;
    String message;
    Long commandId;
    String commandStatus;
    String traceId;
}
