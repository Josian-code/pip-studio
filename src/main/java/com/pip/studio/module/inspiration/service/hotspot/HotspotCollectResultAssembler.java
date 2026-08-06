package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.model.dto.HotspotCollectExecutionContext;
import com.pip.studio.module.inspiration.model.vo.HotspotRefreshVO;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 组装单渠道采集结果。
 *
 * <p>该类只负责把采集执行事实映射为接口响应，不读取数据库、不修改任务状态，
 * 也不执行缓存或外部调用。</p>
 */
@Component
public class HotspotCollectResultAssembler {

    HotspotRefreshVO skipped(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            String reason,
            Map<String, Object> issue
    ) {
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("资讯渠道 " + channelLabel(channel) + " 未进入采集：" + reason + "。")
                .count(0)
                .refreshedCount(0)
                .channelCount(1)
                .failedCount(0)
                .skippedCount(1)
                .cooldownCount(0)
                .triggerType(context.normalizedTriggerType())
                .plannedChannelCount(1)
                .executedChannelCount(1)
                .partialChannelCount(1)
                .cacheUpdatedCount(0)
                .trendPointCount(0)
                .partial(true)
                .failedChannels(List.of())
                .rateLimitedChannels(List.of(issue))
                .traceId(String.valueOf(context.jobId()))
                .build();
    }

    HotspotRefreshVO completed(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            HotspotPersistenceService.PersistResult result,
            int failedCount,
            int skippedCount,
            int cooldownCount,
            int cacheUpdatedCount,
            List<Map<String, Object>> failedChannels,
            List<Map<String, Object>> limitedChannels
    ) {
        HotspotPersistenceService.PersistResult safeResult = result == null
                ? HotspotPersistenceService.PersistResult.empty()
                : result;
        int partialCount = failedCount + skippedCount + cooldownCount;
        return HotspotRefreshVO.builder()
                .ok(true)
                .message(refreshMessage(
                        channelLabel(channel),
                        1,
                        safeResult.fetchedCount(),
                        safeResult.insertedCount(),
                        failedCount,
                        skippedCount,
                        cooldownCount
                ))
                .count(safeResult.fetchedCount())
                .refreshedCount(safeResult.fetchedCount())
                .channelCount(1)
                .failedCount(failedCount)
                .skippedCount(skippedCount)
                .cooldownCount(cooldownCount)
                .batchId(String.valueOf(context.jobId()))
                .triggerType(context.normalizedTriggerType())
                .plannedChannelCount(1)
                .executedChannelCount(1)
                .partialChannelCount(partialCount)
                .degradedChannelCount("restricted".equals(clean(channel.getLifecycleStatus())) ? 1 : 0)
                .qualitySnapshotCount(1)
                .cacheUpdatedCount(cacheUpdatedCount)
                .trendPointCount(safeResult.observationCount())
                .partial(partialCount > 0)
                .canceled(false)
                .failedChannels(failedChannels)
                .rateLimitedChannels(limitedChannels)
                .traceId(String.valueOf(context.jobId()))
                .build();
    }

    HotspotRefreshVO canceled(
            TbInspirationChannel channel,
            HotspotCollectExecutionContext context,
            HotspotPersistenceService.PersistResult result
    ) {
        HotspotPersistenceService.PersistResult safeResult = result == null
                ? HotspotPersistenceService.PersistResult.empty()
                : result;
        return HotspotRefreshVO.builder()
                .ok(true)
                .message("资讯渠道 " + channelLabel(channel) + " 采集任务已取消。")
                .count(safeResult.fetchedCount())
                .refreshedCount(safeResult.fetchedCount())
                .channelCount(1)
                .failedCount(0)
                .skippedCount(0)
                .cooldownCount(0)
                .batchId(String.valueOf(context.jobId()))
                .triggerType(context.normalizedTriggerType())
                .plannedChannelCount(1)
                .executedChannelCount(1)
                .partialChannelCount(1)
                .qualitySnapshotCount(1)
                .cacheUpdatedCount(0)
                .trendPointCount(safeResult.observationCount())
                .partial(true)
                .canceled(true)
                .failedChannels(List.of())
                .rateLimitedChannels(List.of())
                .traceId(String.valueOf(context.jobId()))
                .build();
    }

    private String refreshMessage(
            String channelLabel,
            int channelCount,
            int fetchedCount,
            int insertedCount,
            int failedCount,
            int skippedCount,
            int cooldownCount
    ) {
        String label = JsonPayloads.valueOrEmpty(channelLabel);
        if (!label.isBlank()) {
            return "资讯渠道 " + label + " 采集完成：抓取 " + fetchedCount
                    + " 条，新增 " + insertedCount
                    + " 条，失败 " + failedCount
                    + " 个，跳过 " + skippedCount
                    + " 个，冷却 " + cooldownCount + " 个。";
        }
        return "热点刷新完成：启用渠道 " + channelCount
                + " 个，抓取 " + fetchedCount
                + " 条，新增 " + insertedCount
                + " 条，失败 " + failedCount
                + " 个，跳过 " + skippedCount
                + " 个，冷却 " + cooldownCount + " 个。";
    }

    private String channelLabel(TbInspirationChannel channel) {
        String name = clean(channel == null ? "" : channel.getChannelName());
        return name.isBlank() ? clean(channel == null ? "" : channel.getChannelKey()) : name;
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
