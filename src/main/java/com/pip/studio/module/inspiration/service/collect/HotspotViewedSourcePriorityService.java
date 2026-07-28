package com.pip.studio.module.inspiration.service.collect;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationUserFollow;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.service.limit.HotspotRateLimitService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * 用户正在查看订阅来源时，为该来源申请受限、短时、可过期的调度优先级。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HotspotViewedSourcePriorityService {

    private final TbInspirationUserFollowMapper followMapper;
    private final TbInspirationChannelMapper channelMapper;
    private final HotspotRateLimitService rateLimitService;
    private final Clock clock;

    /**
     * 为当前用户已订阅且可采集的频道设置短时优先级。失败不影响读取接口。
     *
     * @return 是否成功写入新的提权提示
     */
    public boolean prioritize(WorkspaceRequestContext context, Long channelId) {
        if (context == null
                || context.getWorkspaceId() == null
                || context.getOperatorUserId() == null
                || channelId == null) {
            return false;
        }
        try {
            Long followCount = followMapper.selectCount(
                    new LambdaQueryWrapper<TbInspirationUserFollow>()
                            .eq(TbInspirationUserFollow::getWorkspaceId, context.getWorkspaceId())
                            .eq(TbInspirationUserFollow::getUserId, context.getOperatorUserId())
                            .eq(TbInspirationUserFollow::getFollowScene, "subscription")
                            .eq(TbInspirationUserFollow::getTargetType, "channel")
                            .eq(TbInspirationUserFollow::getTargetId, channelId)
                            .eq(TbInspirationUserFollow::getFollowStatus, "active")
            );
            if (followCount == null || followCount <= 0L) {
                return false;
            }
            TbInspirationChannel channel = channelMapper.selectById(channelId);
            if (!isReadableCollectableChannel(context, channel)) {
                return false;
            }
            HotspotRateLimitService.ViewedSourcePriorityResult permit =
                    rateLimitService.reserveViewedSourcePriority(
                            context.getWorkspaceId(),
                            channelId
                    );
            if (permit == null || !permit.reserved()) {
                return false;
            }
            LocalDateTime now = LocalDateTime.now(clock);
            return channelMapper.markViewingPriority(
                    channelId,
                    now,
                    now.plusSeconds(permit.ttlSeconds()),
                    HotspotCollectTriggerTypeEnum.VIEWING.getValue()
            ) > 0;
        } catch (Exception ex) {
            log.warn("订阅来源短时提权失败，workspaceId={}, channelId={}",
                    context.getWorkspaceId(), channelId, ex);
            return false;
        }
    }

    private boolean isReadableCollectableChannel(
            WorkspaceRequestContext context,
            TbInspirationChannel channel
    ) {
        if (channel == null
                || !isSubscriptionSource(channel)
                || !Boolean.TRUE.equals(channel.getSubscriptionEnabled())
                || !"executable_channel".equals(clean(channel.getEntryType()))
                || !"active".equals(clean(channel.getLifecycleStatus()))
                || !"ready".equals(clean(channel.getConfigStatus()))
                || !"allowed".equals(clean(channel.getComplianceStatus()))
                || "manual".equals(clean(channel.getCollectPolicy()))
                || Boolean.TRUE.equals(channel.getManualRequired())) {
            return false;
        }
        if ("system".equals(clean(channel.getSourceScope()))) {
            return channel.getWorkspaceId() == null;
        }
        return "workspace".equals(clean(channel.getSourceScope()))
                && Objects.equals(context.getWorkspaceId(), channel.getWorkspaceId());
    }

    private boolean isSubscriptionSource(TbInspirationChannel channel) {
        if ("rss".equals(clean(channel.getSourceKind()))) {
            return true;
        }
        return "html".equals(clean(channel.getSourceKind()))
                && "html".equals(clean(channel.getCollectMode()))
                && "generic_html".equals(clean(channel.getAdapterCode()))
                && JsonPayloads.parseJson(channel.getMetaJson()).path("htmlToRss").asBoolean(false);
    }

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
