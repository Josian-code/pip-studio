package com.pip.studio.module.inspiration.service.application;

import com.pip.studio.module.inspiration.model.form.HotspotDetailForm;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.form.HotspotTrendForm;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelStatusVO;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelVO;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailVO;
import com.pip.studio.module.inspiration.model.vo.HotspotFilterVO;
import com.pip.studio.module.inspiration.model.vo.HotspotIndustryVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.model.vo.HotspotTrendVO;
import com.pip.studio.module.inspiration.model.vo.InspirationContentStatusVO;
import com.pip.studio.module.inspiration.model.vo.InspirationSubscriptionDetailVO;
import com.pip.studio.module.inspiration.service.content.OriginalContentFetchService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotChannelGovernanceQueryService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotFilterQueryService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLiveQueryService;
import com.pip.studio.module.inspiration.service.subscription.InspirationSubscriptionQueryService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotTrendService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * 热榜只读用例入口。
 *
 * <p>只负责把 HTTP 用例映射到对应的读服务，不承载 SQL、缓存或正文处理细节。</p>
 */
@Service
@RequiredArgsConstructor
public class HotspotQueryFacade {

    private final HotspotLiveQueryService liveQueryService;
    private final HotspotFilterQueryService filterQueryService;
    private final HotspotChannelGovernanceQueryService channelGovernanceQueryService;
    private final HotspotTrendService trendService;
    private final InspirationSubscriptionQueryService subscriptionQueryService;
    private final OriginalContentFetchService originalContentFetchService;

    public HotspotListVO list(HotspotListForm form, WorkspaceRequestContext context) {
        return liveQueryService.listHotspots(form, context);
    }

    public HotspotDetailVO detail(HotspotDetailForm form) {
        return liveQueryService.detail(form);
    }

    public InspirationSubscriptionDetailVO sourceDetail(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long channelItemId
    ) {
        return subscriptionQueryService.hotspotSourceDetail(context, hotspotItemId, channelItemId);
    }

    public InspirationContentStatusVO sourceContentStatus(
            WorkspaceRequestContext context,
            Long hotspotItemId,
            Long channelItemId
    ) {
        return originalContentFetchService.hotspotSourceStatus(context, hotspotItemId, channelItemId);
    }

    public HotspotTrendVO trend(HotspotTrendForm form) {
        return trendService.trend(form);
    }

    public HotspotFilterVO filters() {
        return filterQueryService.listFilters();
    }

    public List<HotspotChannelVO> channels() {
        return filterQueryService.listSourceFilters();
    }

    public List<HotspotChannelStatusVO> channelStatuses(
            String status,
            String region,
            String collectMode,
            Integer limit,
            Integer offset
    ) {
        return channelGovernanceQueryService.listChannelStatuses(status, region, collectMode, limit, offset);
    }

    public List<HotspotIndustryVO> industries() {
        return filterQueryService.listIndustryFilters();
    }
}
