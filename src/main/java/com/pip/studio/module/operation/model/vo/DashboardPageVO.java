package com.pip.studio.module.operation.model.vo;

import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Builder;
import lombok.Value;

/**
 * 工作台首页聚合响应。
 */
@Value
@Builder
@Schema(name = "DashboardPageVO", description = "工作台首页聚合响应")
public class DashboardPageVO {

    @Schema(description = "是否成功")
    Boolean ok;

    @Schema(description = "会话摘要")
    JsonNode session;

    @Schema(description = "当前账号")
    JsonNode account;

    @Schema(description = "账号列表")
    JsonNode accounts;

    @Schema(description = "热点列表")
    JsonNode hotspots;

    @Schema(description = "灵感列表")
    JsonNode ideas;

    @Schema(description = "作品列表")
    JsonNode works;

    @Schema(description = "可继续打开或引用的近期中立作品摘要，独立于文章分页")
    JsonNode recentWorks;

    @Schema(description = "草稿列表")
    JsonNode drafts;

    @Schema(description = "发布记录")
    JsonNode records;

    @Schema(description = "近期任务")
    JsonNode recentTasks;

    @Schema(description = "主题选项")
    JsonNode themes;

    @Schema(description = "风格选项")
    JsonNode styles;

    @Schema(description = "人设选项")
    JsonNode personas;

    @Schema(description = "账号就绪状态")
    JsonNode readiness;

    @Schema(description = "草稿额度")
    JsonNode draftQuota;

    @Schema(description = "提醒列表")
    JsonNode alerts;

    @Schema(description = "热点状态")
    JsonNode hotspotStatus;

    @Schema(description = "热点库存")
    JsonNode hotspotInventory;

    @Schema(description = "热点设置")
    JsonNode hotspotSettings;

    @Schema(description = "分页信息")
    JsonNode pagination;
}
