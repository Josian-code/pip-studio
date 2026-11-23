package com.pip.studio.module.inspiration.service.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotCollectModeEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchChannelDTO;
import com.pip.studio.module.inspiration.model.dto.HotspotFetchResult;
import org.springframework.stereotype.Service;

/**
 * 执行单渠道外部抓取。
 *
 * <p>负责把已解析的渠道采集计划路由到内置 Adapter 或通用 RSS/JSON/HTML 抓取服务。
 * 本层不处理锁、Job、持久化、缓存或结果响应。</p>
 */
@Service
public class HotspotChannelFetchService {

    /** 当前响应或渠道明确分页范围必须完整消费，不在应用层按条目数截断。 */
    private static final int UNBOUNDED_FETCH_LIMIT = 0;

    private final HotspotSourceFetchService sourceFetchService;
    private final HotspotBuiltinAdapterService builtinAdapterService;
    private final HotspotCollectPlanService collectPlanService;

    public HotspotChannelFetchService(
            HotspotSourceFetchService sourceFetchService,
            HotspotBuiltinAdapterService builtinAdapterService,
            HotspotCollectPlanService collectPlanService
    ) {
        this.sourceFetchService = sourceFetchService;
        this.builtinAdapterService = builtinAdapterService;
        this.collectPlanService = collectPlanService;
    }

    HotspotFetchResult fetchFirstFollow(TbInspirationChannel channel, Long workspaceId, Long userId) {
        if (Boolean.TRUE.equals(channel.getHotlistEnabled()) || HotspotCollectModeEnum.isAdapterValue(channel.getCollectMode())) {
            return fetch(channel);
        }
        return sourceFetchService.fetchFirstFollow(collectPlanService.fetchChannel(channel), workspaceId, userId);
    }

    HotspotFetchResult fetch(TbInspirationChannel channel) {
        HotspotFetchChannelDTO requestChannel = collectPlanService.fetchChannel(channel);
        if (HotspotCollectModeEnum.isAdapterValue(channel == null ? "" : channel.getCollectMode())) {
            if (builtinAdapterService == null) {
                throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点内置 adapter 服务不可用");
            }
            return builtinAdapterService.fetchResult(
                    channel.getAdapterCode(),
                    requestChannel,
                    UNBOUNDED_FETCH_LIMIT
            );
        }
        if (sourceFetchService == null) {
            throw new BusinessException(Code.HOTSPOT_SOURCE_REQUEST_FAILED, "热点来源采集服务不可用");
        }
        return sourceFetchService.fetchResult(requestChannel, UNBOUNDED_FETCH_LIMIT);
    }
}
