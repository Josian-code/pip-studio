package com.pip.studio.module.admin.model.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

import java.util.List;

/**
 * 管理后台实时事件响应。
 */
@Value
@Builder
@Schema(name = "AdminEventVO", description = "管理后台实时事件响应")
public class AdminEventVO {

    AdminQueueStatsVO queueStats;
    AdminQueueSettingsVO queueSettings;
    List<AdminTaskVO> tasks;
}
