package com.pip.studio.module.account.model.dto;

import com.pip.studio.module.publish.model.dto.PublishStatisticsDTO;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/** 后台平台页在目录物理分页之后组合各 Owner 的有界摘要，不改变持久化目录投影。 */
public record SocialPlatformAdminSummaryDTO(
        @Schema(description = "原目录聚合行，不展开租户账号详情") SocialPlatformCatalogRowDTO platform,
        @Schema(description = "平台真实登记场景的形式，不代表适配器或实时发送能力") List<String> supportedContentTypes,
        @Schema(description = "发布 Owner 按当前页平台批量汇总的真实统计") PublishStatisticsDTO publishStatistics) {}
