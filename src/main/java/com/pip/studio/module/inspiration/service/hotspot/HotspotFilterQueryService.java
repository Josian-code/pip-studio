package com.pip.studio.module.inspiration.service.hotspot;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.pip.studio.common.util.JsonPayloads;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelVO;
import com.pip.studio.module.inspiration.model.vo.HotspotFilterVO;
import com.pip.studio.module.inspiration.model.vo.HotspotIndustryVO;
import com.pip.studio.module.inspiration.service.content.InspirationAssetUrlService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 热点筛选项只读查询服务，读取平台渠道和行业字典，不触发采集。
 */
@Service
public class HotspotFilterQueryService {

    private final TbInspirationChannelMapper channelMapper;
    private final TbInspirationIndustryMapper industryMapper;
    private final TbInspirationPlatformMapper platformMapper;
    private InspirationAssetUrlService assetUrlService;

    @Autowired
    public HotspotFilterQueryService(
            TbInspirationChannelMapper channelMapper,
            TbInspirationIndustryMapper industryMapper,
            TbInspirationPlatformMapper platformMapper
    ) {
        this.channelMapper = channelMapper;
        this.industryMapper = industryMapper;
        this.platformMapper = platformMapper;
    }

    public HotspotFilterQueryService(
            TbInspirationChannelMapper channelMapper,
            TbInspirationIndustryMapper industryMapper
    ) {
        this(channelMapper, industryMapper, null);
    }

    @Autowired(required = false)
    public void setAssetUrlService(InspirationAssetUrlService assetUrlService) {
        this.assetUrlService = assetUrlService;
    }

    /**
     * 一次查询热榜页面需要的渠道和行业筛选项。
     *
     * @return 热榜筛选项
     */
    public HotspotFilterVO listFilters() {
        return HotspotFilterVO.builder()
                .channels(listSourceFilters())
                .industries(listIndustryFilters())
                .build();
    }

    /**
     * 查询热点渠道筛选项。
     *
     * @return 渠道筛选项列表
     */
    public List<HotspotChannelVO> listSourceFilters() {
        if (channelMapper == null) {
            return List.of();
        }
        List<TbInspirationChannel> channels = channelMapper.selectList(new LambdaQueryWrapper<TbInspirationChannel>()
                .eq(TbInspirationChannel::getHotlistEnabled, true)
                .eq(TbInspirationChannel::getEntryType, "executable_channel")
                .eq(TbInspirationChannel::getConfigStatus, "ready")
                .eq(TbInspirationChannel::getComplianceStatus, "allowed")
                .ne(TbInspirationChannel::getCollectPolicy, "manual")
                .eq(TbInspirationChannel::getManualRequired, false)
                .eq(TbInspirationChannel::getLifecycleStatus, "active")
                .orderByAsc(TbInspirationChannel::getSortWeight)
                .orderByAsc(TbInspirationChannel::getChannelKey));
        Map<Long, TbInspirationPlatform> platforms = platformsById(channels);
        return (channels == null ? List.<TbInspirationChannel>of() : channels).stream()
                .filter(channel -> "active".equals(clean(channel.getLifecycleStatus())))
                .filter(channel -> "executable_channel".equals(clean(channel.getEntryType())))
                .filter(channel -> "ready".equals(clean(channel.getConfigStatus())))
                .filter(channel -> "allowed".equals(clean(channel.getComplianceStatus())))
                .filter(channel -> !"manual".equals(clean(channel.getCollectPolicy())))
                .filter(channel -> !Boolean.TRUE.equals(channel.getManualRequired()))
                .filter(channel -> platformMapper == null || platforms.containsKey(channel.getPlatformId()))
                .map(channel -> {
                    TbInspirationPlatform platform = platforms.get(channel.getPlatformId());
                    String platformKey = platform == null ? "" : clean(platform.getPlatformKey());
                    String platformName = platform == null ? platformKey : clean(platform.getPlatformName());
                    return HotspotChannelVO.builder()
                        .channelId(channel.getId())
                        .platformId(platform == null ? channel.getPlatformId() : platform.getId())
                        .key(channel.getChannelKey())
                        .label(channelLabel(channel, platformName))
                        .platformKey(platformKey)
                        .platformName(platformName)
                        .platformLogoUrl(platformLogoUrl(platform))
                        .collectMode(channel.getCollectMode())
                        .status(channel.getLifecycleStatus())
                        .primaryHotlist(Boolean.TRUE.equals(channel.getPrimaryHotlist()))
                        .enabled("active".equals(clean(channel.getLifecycleStatus())))
                        .count(0L)
                        .build();
                })
                .toList();
    }

    /**
     * 查询热点行业筛选项。
     *
     * @return 行业筛选项列表
     */
    public List<HotspotIndustryVO> listIndustryFilters() {
        List<TbInspirationIndustry> industries = industryMapper.selectList(new LambdaQueryWrapper<TbInspirationIndustry>()
                .eq(TbInspirationIndustry::getClassificationScope, "content")
                .eq(TbInspirationIndustry::getVisible, true)
                .eq(TbInspirationIndustry::getLifecycleStatus, "active")
                .orderByAsc(TbInspirationIndustry::getSortWeight)
                .orderByAsc(TbInspirationIndustry::getIndustryKey));
        return (industries == null ? List.<TbInspirationIndustry>of() : industries).stream()
                .map(industry -> HotspotIndustryVO.builder()
                        .key(industry.getIndustryKey())
                        .label(industry.getIndustryName())
                        .enabled(true)
                        .count(0L)
                        .build())
                .toList();
    }

    private Map<Long, TbInspirationPlatform> platformsById(List<TbInspirationChannel> channels) {
        if (platformMapper == null || channels == null || channels.isEmpty()) {
            return Map.of();
        }
        List<Long> platformIds = channels.stream()
                .map(TbInspirationChannel::getPlatformId)
                .filter(id -> id != null && id > 0)
                .distinct()
                .toList();
        if (platformIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, TbInspirationPlatform> result = new HashMap<>();
        List<TbInspirationPlatform> platforms = platformMapper.selectList(
                new LambdaQueryWrapper<TbInspirationPlatform>()
                        .in(TbInspirationPlatform::getId, platformIds)
                        .eq(TbInspirationPlatform::getLifecycleStatus, "active")
        );
        (platforms == null ? List.<TbInspirationPlatform>of() : platforms)
                .stream()
                .filter(platform -> "active".equals(clean(platform.getLifecycleStatus())))
                .forEach(platform -> result.put(platform.getId(), platform));
        return result;
    }

    private String channelLabel(TbInspirationChannel channel, String platformName) {
        String platform = clean(platformName);
        String name = clean(channel == null ? "" : channel.getChannelName());
        if (platform.isBlank()) {
            return name;
        }
        if (name.isBlank() || platform.equals(name)) {
            return platform;
        }
        return platform + " · " + name;
    }

    private String platformLogoUrl(TbInspirationPlatform platform) {
        if (platform == null) {
            return "";
        }
        if (assetUrlService == null) {
            return firstNotBlank(platform.getLogoSourceUrl(), platform.getLogoStorageKey());
        }
        return assetUrlService.resolve(platform.getLogoSourceUrl(), platform.getLogoStorageKey());
    }

    private String firstNotBlank(String... values) {
        if (values == null) {
            return "";
        }
        for (String value : values) {
            String candidate = clean(value);
            if (!candidate.isBlank()) {
                return candidate;
            }
        }
        return "";
    }

    private String clean(String value) {
        return JsonPayloads.valueOrEmpty(value).trim();
    }
}
