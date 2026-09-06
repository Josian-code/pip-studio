package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationUserFollowMapper;
import com.pip.studio.module.inspiration.service.ops.HotspotRateLimitService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotViewedSourcePriorityServiceTest {

    @Mock
    private TbInspirationUserFollowMapper followMapper;
    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private HotspotRateLimitService rateLimitService;

    @Test
    void disabledReadingPriorityDoesNotReadChannelsOrReserveQuota() {
        var config = org.mockito.Mockito.mock(com.pip.studio.module.inspiration.service.ops.InspirationNewsConfigService.class);
        var policy = com.pip.studio.module.inspiration.service.ops.InspirationConfigPolicy.effective("subscription", null);
        when(config.effectiveConfig("subscription")).thenReturn(policy.put("viewedSourcePriorityEnabled", false));
        var service = new HotspotViewedSourcePriorityService(followMapper, channelMapper, rateLimitService, Clock.systemUTC());
        service.setConfigService(config);
        assertThat(service.prioritize(WorkspaceRequestContext.builder().workspaceId(10L).operatorUserId(20L).build(), 301L))
                .isFalse();
        org.mockito.Mockito.verifyNoInteractions(followMapper, channelMapper, rateLimitService);
    }

    @Test
    void prioritizesOnlyFollowedCollectableSubscriptionChannel() {
        Clock clock = Clock.fixed(Instant.parse("2026-07-15T01:00:00Z"), ZoneOffset.UTC);
        HotspotViewedSourcePriorityService service = new HotspotViewedSourcePriorityService(
                followMapper,
                channelMapper,
                rateLimitService,
                clock
        );
        WorkspaceRequestContext context = WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(301L);
        channel.setSourceScope("system");
        channel.setSourceKind("rss");
        channel.setWorkspaceId(null);
        channel.setHotlistEnabled(false);
        channel.setSubscriptionEnabled(true);
        channel.setEntryType("executable_channel");
        channel.setLifecycleStatus("active");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("on_follow");
        channel.setManualRequired(false);
        when(followMapper.selectCount(any(Wrapper.class))).thenReturn(1L);
        when(channelMapper.selectById(301L)).thenReturn(channel);
        when(rateLimitService.reserveViewedSourcePriority(10L, 301L))
                .thenReturn(HotspotRateLimitService.ViewedSourcePriorityResult.reserved(90));
        when(channelMapper.markViewingPriority(
                eq(301L),
                any(LocalDateTime.class),
                any(LocalDateTime.class),
                eq("viewing")
        )).thenReturn(1);

        boolean prioritized = service.prioritize(context, 301L);

        assertThat(prioritized).isTrue();
        verify(channelMapper).markViewingPriority(
                301L,
                LocalDateTime.of(2026, 7, 15, 1, 0),
                LocalDateTime.of(2026, 7, 15, 1, 1, 30),
                "viewing"
        );
    }
}
