package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.enums.HotspotCollectTriggerTypeEnum;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationUserFollow;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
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
    private com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService configService;

    /** 注入阅读提速开关，不影响普通定时采集或手动刷新。 */
    @org.springframework.beans.factory.annotation.Autowired
    public void setConfigService(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService service) {
        this.configService = service;
    }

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
            if (configService != null
                    && !configService.effectiveConfig("subscription").path("viewedSourcePriorityEnabled").asBoolean()) {
                return false;
            }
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

    private String clean(String value) {
        return value == null ? "" : value.trim();
    }
}
