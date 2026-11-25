package com.pip.studio.module.inspiration.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.pip.studio.module.inspiration.entity.TbInspirationChannel;
import com.pip.studio.module.inspiration.entity.TbInspirationChannelItem;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustry;
import com.pip.studio.module.inspiration.entity.TbHotspotItem;
import com.pip.studio.module.inspiration.entity.TbInspirationIndustryRelation;
import com.pip.studio.module.inspiration.entity.TbInspirationPlatform;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationChannelMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationIndustryRelationMapper;
import com.pip.studio.module.inspiration.mapper.TbHotspotItemMapper;
import com.pip.studio.module.inspiration.mapper.TbInspirationPlatformMapper;
import com.pip.studio.module.inspiration.model.dto.HotspotHeatRankRow;
import com.pip.studio.module.inspiration.model.dto.HotspotChannelItemRow;
import com.pip.studio.module.inspiration.model.dto.HotspotSnapshotStateRow;
import com.pip.studio.module.inspiration.model.form.HotspotListForm;
import com.pip.studio.module.inspiration.model.vo.HotspotDetailVO;
import com.pip.studio.module.inspiration.model.vo.HotspotItemVO;
import com.pip.studio.module.inspiration.model.vo.HotspotListVO;
import com.pip.studio.module.inspiration.service.content.InspirationMediaCodec;
import com.pip.studio.module.inspiration.service.hotspot.HotspotLightIndexQueryService;
import com.pip.studio.module.inspiration.service.hotspot.HotspotReadModelAssembler;
import com.pip.studio.module.workspace.model.dto.WorkspaceRequestContext;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.apache.ibatis.session.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class HotspotLightIndexQueryServiceTest {

    @Mock
    private TbHotspotItemMapper itemMapper;

    @Mock
    private TbInspirationIndustryRelationMapper itemIndustryMapper;

    @Mock
    private TbInspirationChannelMapper channelMapper;

    @Mock
    private TbInspirationChannelItemMapper channelItemMapper;

    @Mock
    private TbInspirationIndustryMapper industryMapper;

    @Mock
    private TbInspirationPlatformMapper platformMapper;

    @BeforeEach
    void initMyBatisMetadata() {
        initTableInfo(TbHotspotItem.class);
        initTableInfo(TbInspirationIndustryRelation.class);
        initTableInfo(TbInspirationChannel.class);
        initTableInfo(TbInspirationChannelItem.class);
        initTableInfo(TbInspirationIndustry.class);
        initTableInfo(TbInspirationPlatform.class);
    }

    @Test
    void listHotspotsFromPostgresBuildsFallbackPayloadFromChannelFacts() {
        TbInspirationChannel channel = channel(11L, "hacker-news-top", "hacker-news", "Top", "html");
        channel.setRegionOverride("international");
        channel.setLanguageOverride("en");
        TbHotspotItem item = item(101L, 201L, "[201]");
        item.setHeatScore(new BigDecimal("91.2500"));
        TbInspirationChannelItem channelItem = channelItem(201L, 11L, "hacker-news-top", "hacker-news", 3);
        when(channelMapper.selectList(any())).thenReturn(List.of(channel), List.of(channel));
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(1L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(item));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(channelItem));
        when(platformMapper.selectList(any())).thenReturn(List.of(platform(1011L, "hacker-news", "Hacker News")));
        when(itemIndustryMapper.selectList(any())).thenReturn(List.of(itemIndustry("ai")));
        when(industryMapper.selectList(any())).thenReturn(List.of(industry("ai", "AI")));

        HotspotListVO result = service().listHotspotsFromPostgres(new HotspotListForm());

        assertThat(result.getOk()).isTrue();
        assertThat(result.getCacheStatus()).isEqualTo("fallback");
        assertThat(result.getPartial()).isFalse();
        assertThat(result.getChannels()).hasSize(1);
        assertThat(result.getChannels().getFirst())
                .extracting(
                        "channelId",
                        "platformId",
                        "key",
                        "platformKey",
                        "platformLogoUrl",
                        "label",
                        "region",
                        "language",
                        "primaryHotlist",
                        "collectMode",
                        "count"
                )
                .containsExactly(
                        11L,
                        1011L,
                        "hacker-news-top",
                        "hacker-news",
                        "assets/images/platform-logos/hacker-news.png",
                        "Hacker News · Top",
                        "international",
                        "en",
                        true,
                        "html",
                        0L
                );
        assertThat(result.getHotspotInventory().getCurrentCount()).isEqualTo(1L);

        HotspotItemVO row = result.getItems().getFirst();
        assertThat(row.getId()).isEqualTo(101L);
        assertThat(row.getHotspotKey()).isEqualTo("hotspot:ai:101");
        assertThat(row.getChannelItemKey()).isEqualTo("hacker-news-top:external:201");
        assertThat(row.getKeyVersion()).isEqualTo("v1.2.1");
        assertThat(row.getChannelKey()).isEqualTo("hacker-news-top");
        assertThat(row.getChannelName()).isEqualTo("Top");
        assertThat(row.getPlatformLogoUrl()).isEqualTo("assets/images/platform-logos/hacker-news.png");
        assertThat(row.getClickUrl()).isEqualTo("https://news.ycombinator.com/item?id=201");
        assertThat(row.getRankNo()).isEqualTo(3);
        assertThat(row.getHeatRankNo()).isEqualTo(1);
        assertThat(row.getRawHeatText()).isEqualTo("128 points");
        assertThat(row.getRawHeatValue()).isEqualTo(128D);
        assertThat(row.getIndustries()).extracting("key", "label")
                .containsExactly(tuple("ai", "AI"));
        assertThat(row.getPlatformChannels().getFirst().getMetricJson()).isEqualTo("{\"points\":128}");
        assertThat(row.getHeatEvidence().getMetricJson()).isEqualTo("{\"points\":128}");
        assertThat(row.getHeatScore()).isEqualTo(91.25D);
        assertThat(row.getPublishedAt()).isEqualTo("2026-07-01T08:00:00Z");
        assertThat(row.getFirstSeenAt()).isEqualTo("2026-07-01T08:00:00Z");
        assertThat(row.getLastSeenAt()).isEqualTo("2026-07-01T08:30:00Z");
        assertThat(result.getFetchedAt()).isEqualTo("2026-07-01T08:30:00Z");
        assertThat(row.getPlatformChannels()).hasSize(1);
        assertThat(row.getPlatformChannels().getFirst().getBoardKey()).isEqualTo("hacker-news-top");
        assertThat(row.getPlatformChannels().getFirst().getPlatformLogoUrl())
                .isEqualTo("assets/images/platform-logos/hacker-news.png");
    }

    @Test
    void globalHotlistListsEachSourceChannelOnce() {
        var hot = channel(11L, "weibo-hot", "weibo", "热搜", "adapter");
        var news = channel(12L, "weibo-news", "weibo", "要闻", "adapter");
        news.setPlatformId(hot.getPlatformId());
        var baidu = channel(13L, "baidu-hot", "baidu", "热搜", "adapter");
        when(channelMapper.selectList(any())).thenReturn(List.of(), List.of(hot, news, baidu));
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(1L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(item(101L, 201L, "[201,202,203,204]")));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(
                channelItem(201L, 11L, "weibo-hot", "weibo", 1),
                channelItem(202L, 12L, "weibo-news", "weibo", 2),
                channelItem(203L, 13L, "baidu-hot", "baidu", 3),
                channelItem(204L, 11L, "weibo-hot", "weibo", 4)));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "weibo", "微博"), platform(1013L, "baidu", "百度")));

        var row = service().listHotspotsFromPostgres(new HotspotListForm()).getItems().getFirst();

        assertThat(row.getSourceLabels()).containsExactly("微博 · 热搜", "微博 · 要闻", "百度 · 热搜");
    }

    @Test
    void keywordSearchNormalizesInputAndUsesDatabaseRelevancePagination() {
        HotspotListForm form = new HotspotListForm();
        form.setKeyword("  ＡＩ   热点  ");
        form.setOffset(30);

        HotspotListVO result = service().listHotspotsFromPostgres(form);

        assertThat(result.getItems()).isEmpty();
        assertThat(form.getKeyword()).isEqualTo("AI 热点");
        verify(itemMapper).countGlobalSearchHotspots(
                eq("AI 热点"),
                eq(""),
                isNull(),
                isNull(),
                any(LocalDateTime.class)
        );
        verify(itemMapper).listGlobalSearchHotspots(
                eq("AI 热点"),
                eq(""),
                isNull(),
                isNull(),
                any(LocalDateTime.class),
                eq(30),
                eq(30)
        );
        verify(itemMapper, never()).selectCount(any());
        verify(itemMapper, never()).selectList(any());
    }

    @Test
    void listHotspotsFromPostgresKeepsPlatformMetadataForHiddenHistoricalPlatform() {
        TbInspirationChannel channel = channel(11L, "tieba-hot", "tieba", "热议", "json");
        TbInspirationPlatform platform = platform(1011L, "tieba", "百度贴吧");
        platform.setCatalogVisible(false);
        when(channelMapper.selectList(any())).thenReturn(List.of(), List.of(channel));
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(1L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(item(101L, 201L, "[201]")));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(
                channelItem(201L, 11L, "tieba-hot", "tieba", 1)
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(platform));

        HotspotItemVO result = service().listHotspotsFromPostgres(new HotspotListForm())
                .getItems()
                .getFirst();

        assertThat(result.getPlatformKey()).isEqualTo("tieba");
        assertThat(result.getPlatformName()).isEqualTo("百度贴吧");
        assertThat(result.getChannelName()).isEqualTo("热议");
        assertThat(result.getSource()).isEqualTo("热议");
    }

    @Test
    void listHotspotsFromPostgresKeepsSourceFactsWhenUpstreamRankIsUnavailable() {
        TbInspirationChannel channel = channel(11L, "smzdm-hot", "smzdm", "今日热门", "adapter");
        TbInspirationChannelItem channelItem =
                channelItem(201L, 11L, "smzdm-hot", "smzdm", 0);
        channelItem.setCoverSourceUrl("https://a.zdmimg.com/article.jpg");
        channelItem.setCurrentRawHeatText("unavailable");
        channelItem.setCurrentRawHeatValue(BigDecimal.ZERO);
        when(channelMapper.selectList(any())).thenReturn(List.of(channel), List.of(channel));
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(1L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(item(101L, 201L, "[201]")));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(channelItem));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "smzdm", "什么值得买")
        ));

        HotspotItemVO result = service().listHotspotsFromPostgres(new HotspotListForm())
                .getItems()
                .getFirst();

        assertThat(result.getPlatformName()).isEqualTo("什么值得买");
        assertThat(result.getChannelName()).isEqualTo("今日热门");
        assertThat(result.getImageUrl()).isEqualTo("https://a.zdmimg.com/article.jpg");
        assertThat(result.getRankNo()).isZero();
        assertThat(result.getPlatformChannels()).hasSize(1);
    }

    @Test
    void listHotspotsFromPostgresKeepsPlatformMetadataForDecayingOffBoardSource() {
        TbInspirationChannel channel = channel(11L, "hupu-hot-posts", "hupu", "热帖", "adapter");
        TbInspirationChannelItem channelItem =
                channelItem(201L, 11L, "hupu-hot-posts", "hupu", 0);
        channelItem.setPresenceStatus("off_board");
        channelItem.setHeatScore(new BigDecimal("1.1400"));
        when(channelMapper.selectList(any())).thenReturn(List.of(), List.of(channel));
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(1L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(item(101L, 201L, "[201]")));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(channelItem));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "hupu", "虎扑")
        ));

        HotspotItemVO result = service().listHotspotsFromPostgres(new HotspotListForm())
                .getItems()
                .getFirst();

        assertThat(result.getPlatformKey()).isEqualTo("hupu");
        assertThat(result.getPlatformName()).isEqualTo("虎扑");
        assertThat(result.getPlatformLogoUrl())
                .isEqualTo("assets/images/platform-logos/hupu.png");
        assertThat(result.getChannelKey()).isEqualTo("hupu-hot-posts");
        assertThat(result.getChannelName()).isEqualTo("热帖");
        assertThat(result.getSource()).isEqualTo("热帖");
        assertThat(result.getPlatformChannels()).hasSize(1);
        assertThat(result.getPlatformChannels().getFirst())
                .extracting("platformName", "channelName", "platformLogoUrl")
                .containsExactly(
                        "虎扑",
                        "热帖",
                        "assets/images/platform-logos/hupu.png"
                );
    }

    @Test
    void listHotspotsFromPostgresLoadsPrimarySourceWhenSourceArrayMissesIt() {
        TbInspirationChannel channel = channel(11L, "hupu-hot-posts", "hupu", "热帖", "adapter");
        TbInspirationChannelItem primary =
                channelItem(201L, 11L, "hupu-hot-posts", "hupu", 0);
        primary.setPresenceStatus("off_board");
        primary.setHeatScore(new BigDecimal("1.1400"));
        when(channelMapper.selectList(any())).thenReturn(List.of(), List.of(channel));
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(1L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(item(101L, 201L, "[202]")));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(primary));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "hupu", "虎扑")
        ));

        HotspotItemVO result = service().listHotspotsFromPostgres(new HotspotListForm())
                .getItems()
                .getFirst();

        assertThat(result.getPlatformName()).isEqualTo("虎扑");
        assertThat(result.getChannelName()).isEqualTo("热帖");
        assertThat(result.getPlatformChannels()).hasSize(1);
        ArgumentCaptor<LambdaQueryWrapper<TbInspirationChannelItem>> sourceQueryCaptor =
                ArgumentCaptor.forClass(LambdaQueryWrapper.class);
        verify(channelItemMapper).selectList(sourceQueryCaptor.capture());
        LambdaQueryWrapper<TbInspirationChannelItem> sourceQuery = sourceQueryCaptor.getValue();
        sourceQuery.getSqlSegment();
        assertThat(sourceQuery.getParamNameValuePairs().values())
                .contains(201L, 202L);
    }

    @Test
    void listHotspotsFromPostgresIgnoresLegacySortAndUsesUnifiedHeatScore() {
        HotspotListForm form = new HotspotListForm();
        form.setSort("heatChange");
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(0L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of());

        service().listHotspotsFromPostgres(form);

        verify(itemMapper).listGlobalHotspots(
                eq(""), isNull(), isNull(), any(LocalDateTime.class), eq(30), eq(0)
        );
        verify(itemMapper, never()).listGlobalHeatRanks(any(), any());
    }

    @Test
    void listHotspotsFromPostgresDefaultsToHeatScoreOrder() {
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(0L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of());

        HotspotListForm form = new HotspotListForm();
        HotspotListVO result = service().listHotspotsFromPostgres(form);

        assertThat(form.getSort()).isEqualTo("heatScore");
        assertThat(result.getPagination().getLimit()).isEqualTo(30);
        verify(itemMapper).listGlobalHotspots(
                eq(""), isNull(), isNull(), any(LocalDateTime.class), eq(30), eq(0)
        );
    }

    @Test
    void listHotspotsFromPostgresPushesIndustryFilterIntoItemQuery() {
        HotspotListForm form = new HotspotListForm();
        form.setIndustryKey("finance");
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(0L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of());

        HotspotListVO result = service().listHotspotsFromPostgres(form);

        assertThat(result.getCacheStatus()).isEqualTo("empty");
        assertThat(result.getItems()).isEmpty();
        assertThat(result.getRefreshRecommended()).isTrue();
        verify(itemMapper).countGlobalHotspots(eq("finance"), isNull(), isNull(), any(LocalDateTime.class));
        verify(itemMapper).listGlobalHotspots(
                eq("finance"), isNull(), isNull(), any(LocalDateTime.class), eq(30), eq(0)
        );
        verify(itemIndustryMapper, never()).selectList(any());
    }

    @Test
    void detailFromPostgresExpandsIndustriesAndChannelOccurrencesWithoutTopicOrEnrichmentFacts() {
        when(itemMapper.selectById(101L)).thenReturn(item(101L, 201L, "[201,202]"));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(
                channelItem(201L, 11L, "hacker-news-top", "hacker-news", 1),
                channelItem(202L, 12L, "techcrunch-ai", "techcrunch", 7)
        ));
        when(channelMapper.selectList(any())).thenReturn(List.of(
                channel(11L, "hacker-news-top", "hacker-news", "Hacker News", "html"),
                channel(12L, "techcrunch-ai", "techcrunch", "TechCrunch", "rss")
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "hacker-news", "Hacker News"),
                platform(1012L, "techcrunch", "TechCrunch")
        ));
        when(itemIndustryMapper.selectList(any())).thenReturn(List.of(itemIndustry("ai"), itemIndustry("tech")));
        when(industryMapper.selectList(any())).thenReturn(List.of(industry("ai", "AI"), industry("tech", "科技")));

        HotspotDetailVO result = service().detailFromPostgres(101L);
        verify(itemMapper, never()).listGlobalHeatRanks(any(), any());

        assertThat(result.getItem().getId()).isEqualTo(101L);
        assertThat(result.getItem().getDisplayTitle()).isEqualTo("AI 模型发布新版本");
        assertThat(result.getItem().getHeatScore()).isEqualTo(88.5D);
        assertThat(result.getIndustries()).extracting("key").containsExactly("ai", "tech");
        assertThat(result.getIndustries().getFirst().getLabel()).isEqualTo("AI");
        assertThat(result.getChannelOccurrences()).extracting("channelKey")
                .containsExactly("hacker-news-top", "techcrunch-ai");
        assertThat(result.getChannelOccurrences().getFirst().getChannelName()).isEqualTo("Hacker News");
        assertThat(result.getChannelOccurrences().getFirst().getPlatformLogoUrl())
                .isEqualTo("assets/images/platform-logos/hacker-news.png");
        assertThat(result.getChannelOccurrences().getFirst().getContentStatus()).isEqualTo("ready");
        assertThat(result.getChannelOccurrences().getFirst().getContentAvailable()).isTrue();
    }

    @Test
    void detailFromPostgresDoesNotMarkMetricOnlyContentAsReadable() {
        when(itemMapper.selectById(101L)).thenReturn(item(101L, 201L, "[201]"));
        TbInspirationChannelItem metricOnly = channelItem(201L, 11L, "wechat-hot", "wechat", 1);
        metricOnly.setTitle("公众号文章");
        metricOnly.setSummary("10.0万");
        metricOnly.setContentBody("10.0万");
        metricOnly.setContentSizeBytes(7L);
        when(channelItemMapper.selectList(any())).thenReturn(List.of(metricOnly));
        when(channelMapper.selectList(any())).thenReturn(List.of(
                channel(11L, "wechat-hot", "wechat", "24h 热文榜", "rss")
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "wechat", "微信公众号")
        ));

        HotspotDetailVO result = service().detailFromPostgres(101L);

        assertThat(result.getChannelOccurrences()).singleElement().satisfies(source -> {
            assertThat(source.getContentStatus()).isEqualTo("unavailable");
            assertThat(source.getContentAvailable()).isFalse();
        });
    }

    @Test
    void detailFromPostgresTreatsBilibiliVideoAsReadableWithoutTextBody() {
        when(itemMapper.selectById(101L)).thenReturn(item(101L, 201L, "[201]"));
        TbInspirationChannelItem bilibili = channelItem(201L, 11L, "bilibili-hot", "bilibili", 1);
        bilibili.setContentBody("");
        bilibili.setContentFormat("none");
        bilibili.setSourceUrl("https://www.bilibili.com/video/BV1RANn6bEAW");
        bilibili.setCanonicalUrl("https://www.bilibili.com/video/BV1RANn6bEAW");
        bilibili.setCoverSourceUrl("https://i1.hdslb.com/bfs/archive/poster.jpg");
        bilibili.setMediaJson("{\"schemaVersion\":2,\"items\":[{\"type\":\"image\",\"sourceUrl\":\"https://i1.hdslb.com/bfs/archive/poster.jpg\"}]}");
        bilibili.setMetaJson("{\"contentEvidence\":{\"status\":\"failed\"}}");
        when(channelItemMapper.selectList(any())).thenReturn(List.of(bilibili));
        TbInspirationChannel bilibiliChannel = channel(11L, "bilibili-hot", "bilibili", "哔哩哔哩热门", "json");
        bilibiliChannel.setRecommendedInspirationType("video");
        when(channelMapper.selectList(any())).thenReturn(List.of(bilibiliChannel));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "bilibili", "哔哩哔哩")
        ));

        HotspotDetailVO result = service().detailFromPostgres(101L);

        assertThat(result.getChannelOccurrences()).singleElement().satisfies(source -> {
            assertThat(source.getContentStatus()).isEqualTo("ready");
            assertThat(source.getContentAvailable()).isTrue();
        });
    }

    @Test
    void detailFromPostgresKeepsOnlyOneRepresentativeOccurrencePerChannel() {
        when(itemMapper.selectById(101L)).thenReturn(item(101L, 201L, "[201,202,203]"));
        TbInspirationChannelItem offBoard = channelItem(201L, 11L, "netease-music-new-songs", "netease-music", 0);
        offBoard.setPresenceStatus("off_board");
        offBoard.setHeatScore(new BigDecimal("43.8"));
        TbInspirationChannelItem lowerRank = channelItem(202L, 11L, "netease-music-new-songs", "netease-music", 3);
        TbInspirationChannelItem topRank = channelItem(203L, 11L, "netease-music-new-songs", "netease-music", 1);
        topRank.setSourceUrl("https://music.163.com/#/song?id=203");
        when(channelItemMapper.selectList(any())).thenReturn(List.of(offBoard, lowerRank, topRank));
        when(channelMapper.selectList(any())).thenReturn(List.of(
                channel(11L, "netease-music-new-songs", "netease-music", "新歌榜", "json")
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "netease-music", "网易云音乐")
        ));

        HotspotDetailVO result = service().detailFromPostgres(101L);

        assertThat(result.getChannelOccurrences()).hasSize(1);
        assertThat(result.getChannelOccurrences().getFirst())
                .extracting("channelName", "latestRank", "channelUrl")
                .containsExactly("新歌榜", 1, "https://music.163.com/#/song?id=203");
    }

    @Test
    void listHotspotsFromPostgresUsesAnotherCurrentSourceWhenPrimarySourceIsOffBoard() {
        TbHotspotItem item = item(101L, 201L, "[201,202]");
        TbInspirationChannelItem offBoardPrimary =
                channelItem(201L, 11L, "hacker-news-top", "hacker-news", 0);
        offBoardPrimary.setPresenceStatus("off_board");
        TbInspirationChannelItem currentSecondary =
                channelItem(202L, 12L, "techcrunch-ai", "techcrunch", 2);
        when(channelMapper.selectList(any())).thenReturn(
                List.of(),
                List.of(channel(12L, "techcrunch-ai", "techcrunch", "TechCrunch", "rss"))
        );
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(1L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(item));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(offBoardPrimary, currentSecondary));
        when(platformMapper.selectList(any())).thenReturn(
                List.of(platform(1012L, "techcrunch", "TechCrunch"))
        );

        HotspotItemVO result = service().listHotspotsFromPostgres(new HotspotListForm())
                .getItems()
                .getFirst();

        assertThat(result.getChannelItemKey()).isEqualTo("techcrunch-ai:external:202");
        assertThat(result.getChannelKey()).isEqualTo("techcrunch-ai");
        assertThat(result.getPlatformKey()).isEqualTo("techcrunch");
        assertThat(result.getRankNo()).isEqualTo(2);
        assertThat(result.getChannelItemId()).isEqualTo(202L);
    }

    @Test
    void listHotspotsFromPostgresUsesChannelFactForChannelView() {
        HotspotListForm form = new HotspotListForm();
        form.setChannelId(11L);
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any()
        )).thenReturn(1L);
        when(itemMapper.listChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any(), anyInt(), anyInt()
        )).thenReturn(List.of(channelRow()));
        TbHotspotItem hotspot = item(101L, 201L, "[201]");
        hotspot.setFirstSeenTime(LocalDateTime.of(2026, 6, 30, 8, 0));
        when(itemMapper.selectByIds(any())).thenReturn(List.of(hotspot));
        when(channelItemMapper.selectByIds(any())).thenReturn(List.of(
                channelItem(201L, 11L, "hacker-news-top", "hacker-news", 9)
        ));
        when(channelMapper.selectList(any())).thenReturn(
                List.of(),
                List.of(channel(11L, "hacker-news-top", "hacker-news", "Top", "html"))
        );
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "hacker-news", "Hacker News")
        ));
        when(itemMapper.snapshotState(any(), any(), anyString(), anyString(), any()))
                .thenReturn(snapshotState(1L, 1L));

        HotspotItemVO result = service().listHotspotsFromPostgres(form).getItems().getFirst();

        assertThat(result.getTitle()).isEqualTo("AI 模型发布新版本");
        assertThat(result.getSummary()).isEqualTo("模型能力升级");
        assertThat(result.getUrl()).isEqualTo("https://news.ycombinator.com/item?id=201");
        assertThat(result.getFirstSeenAt()).isEqualTo("2026-06-30T08:00:00Z");
        assertThat(result.getPublishedAt()).isEqualTo("2026-07-01T08:00:00Z");
        assertThat(result.getRankNo()).isEqualTo(1);
        assertThat(result.getPlatformChannels().getFirst().getRankNo()).isEqualTo(9);
        assertThat(result.getHeatScore()).isEqualTo(88.5D);
        assertThat(result.getChannelItemId()).isEqualTo(201L);
        assertThat(result.getRawHeatText()).isEqualTo("77 points");
        assertThat(result.getChannelCoverageCount()).isEqualTo(1);
        assertThat(result.getHeatRankNo()).isNull();
        verify(itemMapper, never()).selectCount(any());
        verify(itemMapper, never()).listGlobalHeatRanks(any(), any());
    }

    @Test
    void listChannelHotspotsKeepsChannelFactVisibleBeforeNormalizationCompletes() {
        HotspotListForm form = new HotspotListForm();
        form.setChannelId(11L);
        HotspotChannelItemRow row = channelRow(null, 201L, "77 points", "77");
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any()
        )).thenReturn(1L);
        when(itemMapper.listChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any(), anyInt(), anyInt()
        )).thenReturn(List.of(row));
        when(channelItemMapper.selectByIds(any())).thenReturn(List.of(
                channelItem(201L, 11L, "hacker-news-top", "hacker-news", 1)
        ));
        when(channelMapper.selectList(any())).thenReturn(
                List.of(),
                List.of(channel(11L, "hacker-news-top", "hacker-news", "Top", "html"))
        );
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "hacker-news", "Hacker News")
        ));
        when(itemMapper.snapshotState(any(), any(), anyString(), anyString(), any()))
                .thenReturn(snapshotState(1L, 1L));

        HotspotItemVO result = service().listHotspotsFromPostgres(form).getItems().getFirst();

        assertThat(result.getFirstSeenAt()).isEqualTo("2026-07-01T08:00:00Z");
        assertThat(result.getId()).isNull();
        assertThat(result.getHotspotKey()).isEqualTo("channel-item:201");
        assertThat(result.getTitle()).isEqualTo("AI 模型发布新版本");
        assertThat(result.getPlatformName()).isEqualTo("Hacker News");
        assertThat(result.getChannelName()).isEqualTo("Top");
    }

    @Test
    void listHotspotsFromPostgresUsesContinuousHeatRanksAcrossPages() {
        HotspotListForm form = new HotspotListForm();
        form.setOffset(10);
        form.setLimit(2);
        TbHotspotItem first = item(101L, 201L, "[201]");
        TbHotspotItem second = item(102L, 202L, "[202]");
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(12L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of(first, second));
        when(channelItemMapper.selectList(any())).thenReturn(List.of(
                channelItem(201L, 11L, "hacker-news-top", "hacker-news", 1),
                channelItem(202L, 11L, "hacker-news-top", "hacker-news", 2)
        ));
        when(channelMapper.selectList(any())).thenReturn(List.of(
                channel(11L, "hacker-news-top", "hacker-news", "Top", "html")
        ));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "hacker-news", "Hacker News")
        ));

        HotspotListVO result = service().listHotspotsFromPostgres(form);

        assertThat(result.getItems()).extracting(HotspotItemVO::getHeatRankNo)
                .containsExactly(11, 12);
        verify(itemMapper, never()).listGlobalHeatRanks(any(), any());
    }

    @Test
    void listChannelHotspotsUsesAlgorithmRanksWhilePreservingSourceRankEvidence() {
        HotspotListForm form = new HotspotListForm();
        form.setChannelId(11L);
        List<HotspotChannelItemRow> rows = List.of(
                channelRow(101L, 201L, "91 points", "91"),
                channelRow(102L, 202L, "88 points", "88"),
                channelRow(103L, 203L, "77 points", "77")
        );
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any()
        )).thenReturn(3L);
        when(itemMapper.listChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any(), anyInt(), anyInt()
        )).thenReturn(rows);
        when(itemMapper.selectByIds(any())).thenReturn(List.of(
                item(101L, 201L, "[201]"),
                item(102L, 202L, "[202]"),
                item(103L, 203L, "[203]")
        ));
        when(channelItemMapper.selectByIds(any())).thenReturn(List.of(
                channelItem(201L, 11L, "hacker-news-top", "hacker-news", 1),
                channelItem(202L, 11L, "hacker-news-top", "hacker-news", 2),
                channelItem(203L, 11L, "hacker-news-top", "hacker-news", 3)
        ));
        when(channelMapper.selectList(any())).thenReturn(
                List.of(),
                List.of(channel(11L, "hacker-news-top", "hacker-news", "Top", "html"))
        );
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "hacker-news", "Hacker News")
        ));
        when(itemMapper.snapshotState(any(), any(), anyString(), anyString(), any()))
                .thenReturn(snapshotState(1L, 1L));

        HotspotListVO result = service().listHotspotsFromPostgres(form);

        assertThat(result.getItems()).extracting(HotspotItemVO::getRankNo)
                .containsExactly(1, 2, 3);
        assertThat(result.getItems())
                .extracting(item -> item.getPlatformChannels().getFirst().getRankNo())
                .containsExactly(1, 2, 3);
        assertThat(result.getItems())
                .extracting(item -> item.getHeatEvidence().getRankNo())
                .containsExactly(1, 2, 3);
    }

    @Test
    void listChannelHotspotsUsesInjectedUtcClockForFreshnessWindows() {
        HotspotListForm form = new HotspotListForm();
        form.setChannelId(11L);
        LocalDateTime now = LocalDateTime.of(2026, 7, 15, 1, 0);
        LocalDateTime publishedStart = now.minusDays(1);
        LocalDateTime publishedEnd = now;
        form.setPublishedStart(publishedStart);
        form.setPublishedEnd(publishedEnd);
        LocalDateTime cutoff = now.minusDays(7);
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countChannelHotspots(
                null, 11L, "", "", "", "", publishedStart, publishedEnd, cutoff, false, null, null
        )).thenReturn(0L);
        when(itemMapper.listChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any(), anyInt(), anyInt()
        )).thenReturn(List.of());
        when(itemMapper.snapshotState(null, 11L, "", "", cutoff))
                .thenReturn(snapshotState(1L, 1L));
        HotspotLightIndexQueryService service = service(
                Clock.fixed(Instant.parse("2026-07-15T01:00:00Z"), ZoneOffset.ofHours(8))
        );

        HotspotListVO result = service.listHotspotsFromPostgres(form);

        assertThat(result.getItems()).isEmpty();
        verify(itemMapper).countChannelHotspots(
                null, 11L, "", "", "", "", publishedStart, publishedEnd, cutoff, false, null, null
        );
    }

    @Test
    void listHotspotsFromPostgresUsesChannelFactQueryForFollowedScope() {
        HotspotListForm form = new HotspotListForm();
        form.setFollowScope("followed");
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any()
        )).thenReturn(0L);
        when(itemMapper.listChannelHotspots(
                any(), any(), anyString(), anyString(), anyString(), anyString(),
                any(), any(), any(), anyBoolean(), any(), any(), anyInt(), anyInt()
        )).thenReturn(List.of());
        when(itemMapper.snapshotState(any(), any(), anyString(), anyString(), any()))
                .thenReturn(snapshotState(2L, 2L));

        HotspotListVO result = service().listHotspotsFromPostgres(
                form,
                WorkspaceRequestContext.builder()
                        .workspaceId(100L)
                        .operatorUserId(200L)
                        .build()
        );

        assertThat(result.getItems()).isEmpty();
        assertThat(result.getRefreshRecommended()).isFalse();
        verify(itemMapper, never()).selectCount(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void listHotspotsFromPostgresAppliesPublishedRangeAndRetentionToQuery() {
        HotspotListForm form = new HotspotListForm();
        form.setPublishedStart(LocalDateTime.of(2026, 7, 20, 8, 0));
        form.setPublishedEnd(LocalDateTime.of(2026, 7, 21, 8, 0));
        when(channelMapper.selectList(any())).thenReturn(List.of());
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(0L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of());

        service().listHotspotsFromPostgres(form);

        verify(itemMapper).countGlobalHotspots(
                eq(""), eq(form.getPublishedStart()), eq(form.getPublishedEnd()), any(LocalDateTime.class)
        );
        verify(itemMapper).listGlobalHotspots(
                eq(""), eq(form.getPublishedStart()), eq(form.getPublishedEnd()),
                any(LocalDateTime.class), eq(30), eq(0)
        );
    }

    @Test
    void listHotspotsFromPostgresDoesNotReloadChannelFiltersAfterFirstPage() {
        HotspotListForm form = new HotspotListForm();
        form.setOffset(10);
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(0L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of());

        HotspotListVO result = service().listHotspotsFromPostgres(form);

        assertThat(result.getChannels()).isNull();
        verify(channelMapper, never()).selectList(any());
    }

    @Test
    void listHotspotsFromPostgresExcludesChannelsThatCannotExecuteAsPublicHotlists() {
        TbInspirationChannel executable = channel(11L, "hacker-news-top", "hacker-news", "Top", "html");
        TbInspirationChannel manual = channel(12L, "manual-hotlist", "manual", "Manual", "rss");
        manual.setCollectPolicy("manual");
        manual.setManualRequired(true);
        when(channelMapper.selectList(any())).thenReturn(List.of(executable, manual));
        when(platformMapper.selectList(any())).thenReturn(List.of(
                platform(1011L, "hacker-news", "Hacker News"),
                platform(1012L, "manual", "Manual")
        ));
        when(itemMapper.countGlobalHotspots(anyString(), any(), any(), any())).thenReturn(0L);
        when(itemMapper.listGlobalHotspots(anyString(), any(), any(), any(), anyInt(), anyInt()))
                .thenReturn(List.of());

        HotspotListVO result = service().listHotspotsFromPostgres(new HotspotListForm());

        assertThat(result.getChannels())
                .extracting("channelId", "key")
                .containsExactly(tuple(11L, "hacker-news-top"));
        verify(itemMapper).countGlobalHotspots(eq(""), isNull(), isNull(), any(LocalDateTime.class));
    }

    private HotspotLightIndexQueryService service() {
        return service(Clock.systemUTC());
    }

    private HotspotLightIndexQueryService service(Clock clock) {
        return new HotspotLightIndexQueryService(
                itemMapper,
                itemIndustryMapper,
                channelMapper,
                channelItemMapper,
                industryMapper,
                platformMapper,
                new HotspotReadModelAssembler(new InspirationMediaCodec(), null),
                clock
        );
    }

    private TbHotspotItem item(Long id, Long primaryChannelItemId, String sourceChannelItemIdsJson) {
        TbHotspotItem item = new TbHotspotItem();
        item.setId(id);
        item.setHotspotKey("hotspot:ai:101");
        item.setItemFingerprint("fingerprint:ai:101");
        item.setTitle("AI 模型发布新版本");
        item.setSummary("模型能力升级");
        item.setPrimaryChannelItemId(primaryChannelItemId);
        item.setSourceChannelItemIdsJson(sourceChannelItemIdsJson);
        item.setHeatScore(new BigDecimal("88.5"));
        item.setChannelCoverageCount(2);
        item.setPlatformCoverageCount(2);
        item.setTrendStatus("rising");
        item.setDisplayStatus("active");
        item.setFirstSeenTime(LocalDateTime.of(2026, 7, 1, 8, 0));
        item.setLastSeenTime(LocalDateTime.of(2026, 7, 1, 8, 30));
        return item;
    }

    private TbInspirationChannel channel(Long id, String channelKey, String platformKey, String channelName, String collectMode) {
        TbInspirationChannel channel = new TbInspirationChannel();
        channel.setId(id);
        channel.setPlatformId(id + 1000);
        channel.setChannelKey(channelKey);
        channel.setChannelName(channelName);
        channel.setHotlistEnabled(true);
        channel.setSubscriptionEnabled(false);
        channel.setCollectMode(collectMode);
        channel.setPrimaryHotlist(true);
        channel.setLifecycleStatus("active");
        channel.setEntryType("executable_channel");
        channel.setConfigStatus("ready");
        channel.setComplianceStatus("allowed");
        channel.setCollectPolicy("always");
        channel.setManualRequired(false);
        channel.setSubscriptionCatalogVisible(true);
        channel.setSortWeight(10);
        return channel;
    }

    private TbInspirationChannelItem channelItem(Long id, Long channelId, String channelKey, String platformKey, int rank) {
        TbInspirationChannelItem item = new TbInspirationChannelItem();
        item.setId(id);
        item.setChannelId(channelId);
        item.setChannelItemKey(channelKey + ":external:" + id);
        item.setExternalId(String.valueOf(id));
        item.setTitle("AI 模型发布新版本");
        item.setSummary("模型能力升级");
        item.setContentBody("<p>这是来源页面已经确认的真实正文，包含完整事实和上下文。</p>");
        item.setContentSizeBytes(96L);
        item.setSourceUrl("https://news.ycombinator.com/item?id=" + id);
        item.setCanonicalUrl("https://news.ycombinator.com/item?id=" + id);
        item.setCoverSourceUrl("https://img.example.com/" + id + ".png");
        item.setPublishedTime(LocalDateTime.of(2026, 7, 1, 8, 0));
        item.setCurrentRankNo(rank);
        item.setCurrentRawHeatText("128 points");
        item.setCurrentRawHeatValue(new BigDecimal("128"));
        item.setHeatScore(new BigDecimal("91.2"));
        item.setMetricJson("{\"points\":128}");
        item.setPresenceStatus("active");
        item.setFirstSeenTime(LocalDateTime.of(2026, 7, 1, 8, 0));
        item.setLastSeenTime(LocalDateTime.of(2026, 7, 1, 8, 30));
        return item;
    }

    private TbInspirationIndustryRelation itemIndustry(String key) {
        TbInspirationIndustryRelation row = new TbInspirationIndustryRelation();
        row.setTargetType("hotspot_item");
        row.setTargetId(101L);
        row.setIndustryId("ai".equals(key) ? 501L : 502L);
        row.setPrimary("ai".equals(key));
        row.setConfidence(new BigDecimal("0.90"));
        row.setEvidenceJson("{\"reason\":\"keyword\"}");
        row.setClassifierVersion("industry-v1.2.1");
        row.setMatchType("keyword");
        return row;
    }

    private TbInspirationIndustry industry(String key, String name) {
        TbInspirationIndustry row = new TbInspirationIndustry();
        row.setId("ai".equals(key) ? 501L : 502L);
        row.setIndustryKey(key);
        row.setIndustryName(name);
        row.setClassificationScope("content");
        row.setVisible(true);
        row.setLifecycleStatus("active");
        return row;
    }

    private TbInspirationPlatform platform(Long id, String key, String name) {
        TbInspirationPlatform platform = new TbInspirationPlatform();
        platform.setId(id);
        platform.setPlatformKey(key);
        platform.setPlatformName(name);
        platform.setCatalogVisible(true);
        platform.setLogoSourceUrl("assets/images/platform-logos/" + key + ".png");
        platform.setAccessRegion("foreign");
        platform.setNsfw(false);
        return platform;
    }

    private HotspotChannelItemRow channelRow() {
        return channelRow(101L, 201L, "77 points", "77");
    }

    private HotspotChannelItemRow channelRow(
            Long hotspotItemId,
            Long channelItemId,
            String rawHeatText,
            String rawHeatValue
    ) {
        HotspotChannelItemRow row = new HotspotChannelItemRow();
        row.setHotspotItemId(hotspotItemId);
        row.setChannelItemId(channelItemId);
        row.setRawHeatText(rawHeatText);
        row.setRawHeatValue(new BigDecimal(rawHeatValue));
        row.setHeatScore(new BigDecimal("77.5"));
        row.setChannelCount(1);
        row.setSnapshotTime(LocalDateTime.of(2026, 7, 12, 8, 30));
        return row;
    }

    private HotspotSnapshotStateRow snapshotState(Long active, Long fresh) {
        HotspotSnapshotStateRow row = new HotspotSnapshotStateRow();
        row.setActiveChannelCount(active);
        row.setFreshChannelCount(fresh);
        row.setLatestSnapshotTime(LocalDateTime.of(2026, 7, 12, 8, 30));
        return row;
    }

    private void initTableInfo(Class<?> entityType) {
        if (TableInfoHelper.getTableInfo(entityType) == null) {
            TableInfoHelper.initTableInfo(new MapperBuilderAssistant(new Configuration(), ""), entityType);
        }
    }
}
