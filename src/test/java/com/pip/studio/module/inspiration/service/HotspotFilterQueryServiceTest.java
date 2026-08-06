package com.pip.studio.module.inspiration.service;

import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.vo.HotspotChannelVO;
import com.pip.studio.module.inspiration.model.vo.HotspotFilterVO;
import com.pip.studio.module.inspiration.model.vo.HotspotIndustryVO;
import com.pip.studio.module.inspiration.service.hotspot.HotspotFilterQueryService;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotFilterQueryServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;

    @Mock
    private TbInspirationIndustryMapper industryMapper;

    @Mock
    private TbInspirationPlatformMapper platformMapper;

    @BeforeEach
    void initMyBatisMetadata() {
        initTableInfo(TbInspirationChannel.class);
        initTableInfo(TbInspirationIndustry.class);
        initTableInfo(TbInspirationPlatform.class);
    }

    @Test
    void listSourceFiltersOnlyExposesActiveHotlistChannels() {
        when(channelMapper.selectList(any())).thenReturn(List.of(
                channel("weibo-hot", "weibo", "微博热搜", "json", "active", 10),
                channel("douyin-hot", "douyin", "抖音热点", "adapter", "restricted", 20)
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(101L, "weibo", "微博"),
                platform(102L, "douyin", "抖音")
        ));

        List<HotspotChannelVO> result = service().listSourceFilters();

        assertThat(result).hasSize(1);
        assertThat(result.getFirst())
                .extracting("key", "platformKey", "platformLogoUrl", "label", "collectMode", "count")
                .containsExactly(
                        "weibo-hot",
                        "weibo",
                        "assets/images/platform-logos/weibo.png",
                        "微博 · 微博热搜",
                        "json",
                        0L
                );
        Map<String, Boolean> enabledByChannel = result.stream()
                .collect(Collectors.toMap(HotspotChannelVO::getKey, HotspotChannelVO::getEnabled));
        assertThat(enabledByChannel)
                .containsOnly(Map.entry("weibo-hot", true));
    }

    @Test
    void listSourceFiltersExcludesChannelsOwnedByPausedPlatforms() {
        when(channelMapper.selectList(any())).thenReturn(List.of(
                channel("weibo-hot", "weibo", "微博热搜", "json", "active", 10),
                channel("douyin-hot", "douyin", "抖音热点", "adapter", "active", 20)
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(101L, "weibo", "微博", "active")
        ));

        List<HotspotChannelVO> result = service().listSourceFilters();

        assertThat(result)
                .extracting(HotspotChannelVO::getKey)
                .containsExactly("weibo-hot");
    }

    @Test
    void listSourceFiltersExcludesChannelsThatCannotBeScheduled() {
        TbInspirationChannel template = channel("route-template", "weibo", "参数模板", "rss", "active", 10);
        template.setEntryType("route_template");
        TbInspirationChannel pending = channel("pending", "weibo", "配置未完成", "rss", "active", 20);
        pending.setConfigStatus("pending");
        TbInspirationChannel review = channel("review", "weibo", "待合规审核", "rss", "active", 30);
        review.setComplianceStatus("review");
        TbInspirationChannel manual = channel("manual", "weibo", "人工采集", "rss", "active", 40);
        manual.setCollectPolicy("manual");
        TbInspirationChannel intervention = channel("intervention", "weibo", "需要人工介入", "rss", "active", 50);
        intervention.setManualRequired(true);
        TbInspirationChannel ready = channel("ready", "weibo", "可采集热榜", "json", "active", 60);
        when(channelMapper.selectList(any())).thenReturn(List.of(
                template,
                pending,
                review,
                manual,
                intervention,
                ready
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(platform(101L, "weibo", "微博")));

        List<HotspotChannelVO> result = service().listSourceFilters();

        assertThat(result)
                .extracting(HotspotChannelVO::getKey)
                .containsExactly("ready");
    }

    @Test
    void listIndustryFiltersReturnsVisibleActiveIndustryOptions() {
        TbInspirationIndustry ai = industry("ai", "AI", 10);
        TbInspirationIndustry finance = industry("finance", "财经", 20);
        when(industryMapper.selectList(any())).thenReturn(List.of(ai, finance));

        List<HotspotIndustryVO> result = service().listIndustryFilters();

        assertThat(result).hasSize(2);
        assertThat(result.get(0).getKey()).isEqualTo("ai");
        assertThat(result.get(0).getLabel()).isEqualTo("AI");
        assertThat(result.get(0).getEnabled()).isTrue();
        assertThat(result.get(0).getCount()).isEqualTo(0L);
        assertThat(result.get(1).getKey()).isEqualTo("finance");
        assertThat(result.get(1).getCount()).isEqualTo(0L);
    }

    @Test
    void listFiltersReturnsChannelsAndIndustriesInOnePayload() {
        when(channelMapper.selectList(any())).thenReturn(List.of(
                channel("weibo-hot", "weibo", "微博热搜", "json", "active", 10)
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(platform(101L, "weibo", "微博")));
        when(industryMapper.selectList(any())).thenReturn(List.of(industry("ai", "AI", 10)));

        HotspotFilterVO result = service().listFilters();

        assertThat(result.getChannels()).extracting(HotspotChannelVO::getKey).containsExactly("weibo-hot");
        assertThat(result.getIndustries()).extracting(HotspotIndustryVO::getKey).containsExactly("ai");
    }

    private HotspotFilterQueryService service() {
        return new HotspotFilterQueryService(channelMapper, industryMapper, platformMapper);
    }

    private TbInspirationChannel channel(String channelKey, String platformKey, String channelName, String collectMode, String status, int sortWeight) {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setPlatformId("weibo".equals(platformKey) ? 101L : 102L);
        channel.setChannelKey(channelKey);
        channel.setChannelName(channelName);
        channel.setHotlistEnabled(true);
        channel.setSubscriptionEnabled(false);
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("always");
        channel.setManualRequired(false);
        channel.setCollectMode(collectMode);
        channel.setLifecycleStatus(status);
        channel.setSubscriptionCatalogVisible(true);
        channel.setSortWeight(sortWeight);
        return channel;
    }

    private TbInspirationPlatform platform(Long id, String key, String name) {
        return platform(id, key, name, "active");
    }

    private TbInspirationPlatform platform(Long id, String key, String name, String status) {
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(id);
        platform.setPlatformKey(key);
        platform.setPlatformName(name);
        platform.setLogoSourceUrl("assets/images/platform-logos/" + key + ".png");
        platform.setLifecycleStatus(status);
        return platform;
    }

    private TbInspirationIndustry industry(String key, String name, int sortWeight) {
        TbInspirationIndustry industry = new TbInspirationIndustry();
        industry.setIndustryKey(key);
        industry.setIndustryName(name);
        industry.setVisible(true);
        industry.setLifecycleStatus("active");
        industry.setSortWeight(sortWeight);
        return industry;
    }

    private void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }
}
