package com.pip.studio.module.inspiration.service.subscription;

import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryCategoryRow;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryChannelRow;
import com.pip.studio.module.inspiration.model.dto.InspirationDiscoveryPlatformRow;
import com.pip.studio.module.inspiration.model.form.InspirationDiscoveryForm;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryCategoryVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryChannelPageVO;
import com.pip.studio.module.inspiration.model.vo.InspirationDiscoveryPlatformPageVO;
import com.pip.studio.module.material.service.ObjectStorageService;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import com.pip.studio.module.workspace.service.WorkspaceService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InspirationDiscoveryServiceTest {

    @Mock
    private TbInspirationChannelMapper channelMapper;
    @Mock
    private TbInspirationPlatformMapper platformMapper;
    @Mock
    private WorkspaceService workspaceService;
    @Mock
    private ObjectStorageService objectStorageService;

    @Test
    void categoriesPreserveDirectoryOrderAndCounts() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.listDiscoveryCategories()).thenReturn(List.of(
                categoryRow("social", "社交社区", 8L),
                categoryRow("technology", "科技互联网", 5L),
                categoryRow("sport", "体育赛事", 2L),
                categoryRow("consumer", "电商消费", 1L)
        ));

        List<InspirationDiscoveryCategoryVO> result = service().categories(context());

        assertThat(result)
                .extracting("key", "label", "platformCount")
                .containsExactly(
                        org.assertj.core.groups.Tuple.tuple("social", "社交社区", 8L),
                        org.assertj.core.groups.Tuple.tuple("technology", "科技互联网", 5L),
                        org.assertj.core.groups.Tuple.tuple("sport", "体育赛事", 2L),
                        org.assertj.core.groups.Tuple.tuple("consumer", "电商消费", 1L)
                );
    }

    @Test
    void categoriesUseChineseLabelsForEverySupportedType() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        Map<String, String> expectedLabels = Map.ofEntries(
                Map.entry("news", "新闻时事"),
                Map.entry("world", "国际观察"),
                Map.entry("public", "政务与政策"),
                Map.entry("society", "社会议题"),
                Map.entry("weather", "气象与灾害"),
                Map.entry("technology", "科技资讯"),
                Map.entry("ai", "人工智能"),
                Map.entry("hardware", "数码硬件"),
                Map.entry("development", "编程开发"),
                Map.entry("frontend", "前端开发"),
                Map.entry("infra", "云计算与运维"),
                Map.entry("opensource", "开源与软件更新"),
                Map.entry("security", "网络安全"),
                Map.entry("finance", "财经与投资"),
                Map.entry("business", "商业与创业"),
                Map.entry("culture", "图书与写作"),
                Map.entry("history", "历史人文"),
                Map.entry("entertainment", "电影与剧集"),
                Map.entry("music", "音乐"),
                Map.entry("game", "电子游戏"),
                Map.entry("anime", "动画与番剧"),
                Map.entry("comic", "漫画"),
                Map.entry("sport", "综合体育"),
                Map.entry("football", "足球"),
                Map.entry("basketball", "篮球"),
                Map.entry("lifestyle", "购物与优惠"),
                Map.entry("food", "美食与烹饪"),
                Map.entry("travel", "旅行与户外"),
                Map.entry("home", "家居生活"),
                Map.entry("family", "育儿与家庭"),
                Map.entry("fashion", "时尚与美妆"),
                Map.entry("design", "艺术与设计"),
                Map.entry("photo", "摄影与影像"),
                Map.entry("mobility", "汽车与出行"),
                Map.entry("rail", "公共交通与铁路"),
                Map.entry("education", "教育与学习"),
                Map.entry("campus", "高校动态"),
                Map.entry("science", "自然科学"),
                Map.entry("papers", "学术论文"),
                Map.entry("health", "医疗健康"),
                Map.entry("community", "社交与论坛"),
                Map.entry("blog", "个人博客"),
                Map.entry("audio", "播客与访谈"),
                Map.entry("radio", "广播电台"),
                Map.entry("more", "更多来源")
        );
        when(channelMapper.listDiscoveryCategories()).thenReturn(expectedLabels.keySet().stream()
                .map(typeKey -> categoryRow(typeKey, expectedLabels.get(typeKey), 1L))
                .toList());

        Map<String, String> actualLabels = service().categories(context()).stream()
                .collect(Collectors.toMap(
                        InspirationDiscoveryCategoryVO::getKey,
                        InspirationDiscoveryCategoryVO::getLabel
                ));

        assertThat(actualLabels).containsExactlyInAnyOrderEntriesOf(expectedLabels);
        assertThat(actualLabels.values()).allMatch(label -> !label.matches(".*[A-Za-z].*"));
    }

    @Test
    void platformsUseDatabasePaginationAndSourceCategoryFilter() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.countDiscoveryPlatforms("B站", "video", "")).thenReturn(1L);
        when(channelMapper.listDiscoveryPlatforms("B站", "video", "", "hot", 20, 20))
                .thenReturn(List.of(platformRow()));
        InspirationDiscoveryForm form = new InspirationDiscoveryForm();
        form.setKeyword("B站");
        form.setSubscriptionTypeKey("video");
        form.setPageNo(2);
        form.setPageSize(20);

        InspirationDiscoveryPlatformPageVO result = service().platforms(context(), form);

        assertThat(result.getItems()).singleElement()
                .extracting("platformId", "platformName", "channelCount", "subscriberCount")
                .containsExactly(101L, "哔哩哔哩", 6L, 12L);
        assertThat(result.getPageNo()).isEqualTo(2);
        assertThat(result.getTotal()).isEqualTo(1L);
        assertThat(result.getHasMore()).isFalse();
    }

    @Test
    void searchPlatformsIgnoresCurrentCategoryAndInspirationType() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.countDiscoveryPlatforms("微博", "", "")).thenReturn(1L);
        when(channelMapper.listDiscoveryPlatforms("微博", "", "", "hot", 20, 0))
                .thenReturn(List.of(platformRow()));
        InspirationDiscoveryForm form = new InspirationDiscoveryForm();
        form.setKeyword("微博");
        form.setSubscriptionTypeKey("technology");
        form.setInspirationType("image");
        form.setPageSize(20);

        InspirationDiscoveryPlatformPageVO result = service().searchPlatforms(context(), form);

        assertThat(result.getItems()).hasSize(1);
        verify(channelMapper).countDiscoveryPlatforms("微博", "", "");
        verify(channelMapper).listDiscoveryPlatforms("微博", "", "", "hot", 20, 0);
    }

    @Test
    void channelsReturnOnePlatformCatalogPageForCurrentWorkspace() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(platformMapper.selectById(101L)).thenReturn(platform());
        when(channelMapper.countDiscoveryChannels(101L, "UP主", "technology", "video")).thenReturn(1L);
        when(channelMapper.listDiscoveryChannels(10L, 20L, 101L, "UP主", "technology", "video", "catalog", 30, 0))
                .thenReturn(List.of(channelRow()));
        InspirationDiscoveryForm form = new InspirationDiscoveryForm();
        form.setPlatformId(101L);
        form.setKeyword("UP主");
        form.setSubscriptionTypeKey("technology");
        form.setSort("catalog");
        form.setInspirationType("video");

        InspirationDiscoveryChannelPageVO result = service().channels(context(), form);

        assertThat(result.getItems()).singleElement()
                .extracting(
                        "channelId",
                        "channelName",
                        "entryType",
                        "templateRoute",
                        "templateProviderType",
                        "recommendedType",
                        "recommendationReason",
                        "subscriptionAvailable",
                        "subscriptionStatus",
                        "homeUrl",
                        "followed"
                )
                .containsExactly(
                        501L,
                        "UP主投稿",
                        "account_template",
                        "/bilibili/user/video/:uid/:embed?",
                        "rsshub",
                        "video",
                        "频道内容以视频节目为主",
                        true,
                        "available",
                        "https://space.bilibili.com/",
                        false
                );
        assertThat(result.getPlatformId()).isEqualTo(101L);
        assertThat(result.getPlatformName()).isEqualTo("哔哩哔哩");
        verify(channelMapper).listDiscoveryChannels(10L, 20L, 101L, "UP主", "technology", "video", "catalog", 30, 0);
    }

    @Test
    void popularChannelsReturnRssChannelsInsteadOfPlatformCards() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.countDiscoveryChannels(null, "", "", "article")).thenReturn(1L);
        when(channelMapper.listDiscoveryChannels(10L, 20L, null, "", "", "article", "hot", 20, 0))
                .thenReturn(List.of(channelRow()));
        InspirationDiscoveryForm form = new InspirationDiscoveryForm();
        form.setPageSize(20);
        form.setInspirationType("article");

        InspirationDiscoveryChannelPageVO result = service().popularChannels(context(), form);

        assertThat(result.getItems()).singleElement()
                .extracting("channelId", "channelName", "platformName")
                .containsExactly(501L, "UP主投稿", "哔哩哔哩");
        assertThat(result.getPlatformId()).isNull();
        assertThat(result.getTotal()).isEqualTo(1L);
        verify(channelMapper).listDiscoveryChannels(10L, 20L, null, "", "", "article", "hot", 20, 0);
    }

    @Test
    void popularChannelSearchIgnoresCurrentInspirationType() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(channelMapper.countDiscoveryChannels(null, "Twitter", "", "")).thenReturn(0L);
        when(channelMapper.listDiscoveryChannels(10L, 20L, null, "Twitter", "", "", "hot", 20, 0))
                .thenReturn(List.of());
        InspirationDiscoveryForm form = new InspirationDiscoveryForm();
        form.setKeyword("Twitter");
        form.setInspirationType("image");
        form.setPageSize(20);

        InspirationDiscoveryChannelPageVO result = service().popularChannels(context(), form);

        assertThat(result.getItems()).isEmpty();
        verify(channelMapper).countDiscoveryChannels(null, "Twitter", "", "");
        verify(channelMapper).listDiscoveryChannels(10L, 20L, null, "Twitter", "", "", "hot", 20, 0);
    }

    @Test
    void channelsKeepUnavailableCatalogEntriesVisibleAsMaintenance() {
        when(workspaceService.isActiveMember(10L, 20L)).thenReturn(true);
        when(platformMapper.selectById(101L)).thenReturn(platform());
        when(channelMapper.countDiscoveryChannels(101L, "", "", "video")).thenReturn(1L);
        InspirationDiscoveryChannelRow row = channelRow();
        row.setManualRequired(true);
        when(channelMapper.listDiscoveryChannels(10L, 20L, 101L, "", "", "video", "hot", 30, 0))
                .thenReturn(List.of(row));
        InspirationDiscoveryForm form = new InspirationDiscoveryForm();
        form.setPlatformId(101L);
        form.setInspirationType("video");

        InspirationDiscoveryChannelPageVO result = service().channels(context(), form);

        assertThat(result.getItems()).singleElement()
                .extracting("subscriptionAvailable", "subscriptionStatus")
                .containsExactly(false, "maintenance");
    }

    private InspirationDiscoveryService service() {
        return new InspirationDiscoveryService(
                channelMapper,
                platformMapper,
                workspaceService,
                objectStorageService
        );
    }

    private WorkspaceRequestContext context() {
        return WorkspaceRequestContext.builder()
                .workspaceId(10L)
                .operatorUserId(20L)
                .build();
    }

    private InspirationDiscoveryPlatformRow platformRow() {
        InspirationDiscoveryPlatformRow row = new InspirationDiscoveryPlatformRow();
        row.setPlatformId(101L);
        row.setPlatformKey("bilibili");
        row.setPlatformName("哔哩哔哩");
        row.setPlatformType("video");
        row.setSubscriptionTypeKeys("[\"social\",\"video\"]");
        row.setChannelCount(6L);
        row.setSubscriberCount(12L);
        return row;
    }

    private InspirationDiscoveryCategoryRow categoryRow(String typeKey, String typeLabel, long platformCount) {
        InspirationDiscoveryCategoryRow row = new InspirationDiscoveryCategoryRow();
        row.setTypeKey(typeKey);
        row.setTypeLabel(typeLabel);
        row.setPlatformCount(platformCount);
        return row;
    }

    private InspirationDiscoveryChannelRow channelRow() {
        InspirationDiscoveryChannelRow row = new InspirationDiscoveryChannelRow();
        row.setChannelId(501L);
        row.setPlatformId(101L);
        row.setChannelKey("bilibili-up-posts");
        row.setChannelName("UP主投稿");
        row.setEntryType("account_template");
        row.setSubscriptionEnabled(true);
        row.setFollowable(false);
        row.setLifecycleStatus("paused");
        row.setConfigStatus("ready");
        row.setComplianceStatus("allowed");
        row.setManualRequired(false);
        row.setTemplateSchemaJson("{\"uid\":\"string\"}");
        row.setTemplateVersion("v1");
        row.setTemplateRoute("/bilibili/user/video/:uid/:embed?");
        row.setTemplateProviderType("rsshub");
        row.setHomeUrl("https://space.bilibili.com/");
        row.setPlatformKey("bilibili");
        row.setPlatformName("哔哩哔哩");
        row.setRecommendedType("video");
        row.setSubscriberCount(0L);
        row.setFollowed(false);
        return row;
    }

    private TbInspirationPlatform platform() {
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(101L);
        platform.setPlatformKey("bilibili");
        platform.setPlatformName("哔哩哔哩");
        platform.setCatalogVisible(true);
        return platform;
    }
}
