package com.pip.studio.module.inspiration.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

/**
 * 20 号计划的平台、验证渠道、行业和配置初始化契约。
 */
class HotspotChannelSeedConfigTest {

    @Test
    void initDataSeedsOnlyTheVerifiedProductionWhitelist() throws Exception {
        String initSql = initSql();

        assertThat(initSql)
                .contains("INSERT INTO tb_inspiration_platform")
                .contains("CREATE TEMP TABLE tmp_inspiration_channel_seed")
                .contains("INSERT INTO tb_inspiration_channel")
                .contains("jsonb_build_object('validationSample', true)")
                .contains("BEGIN GENERATED HOTSPOT REFERENCE CATALOG")
                .contains("tmp_hotspot_reference_platform_seed")
                .contains("tmp_hotspot_reference_channel_seed")
                .contains("-- Source inventory: 7491 platforms, 150 hotlist records,")
                .contains("--                  10820 RSS records.")
                .contains("-- Production whitelist after strict merge: 4492 platforms, 6044 channels.")
                .contains("-- Initialization keeps only verified channels and parameterized RSS templates.")
                .contains("SET f_channel_name = seed.f_channel_name,\n"
                        + "    f_channel_description = seed.f_channel_description")
                .doesNotContain("tmp_inspiration_recommendation")
                .doesNotContain("'recommendation'");
    }

    @Test
    void generatedCatalogCannotPauseVerifiedExecutableHotlistPlatforms() throws Exception {
        String initSql = initSql();

        assertThat(initSql)
                .contains("runtime_channel.f_hotlist_enabled = true")
                .contains("runtime_channel.f_entry_type = 'executable_channel'")
                .contains("runtime_channel.f_config_status = 'ready'")
                .contains("runtime_channel.f_compliance_status = 'allowed'")
                .contains("WHEN target.f_lifecycle_status = 'restricted' THEN 'restricted'")
                .contains("ELSE 'active'");
    }

    @Test
    void generatedChannelDescriptionsNeverExposeValidationOperationsCopy() throws Exception {
        String initSql = initSql();
        List<String> descriptions = referenceChannelDescriptions(initSql);

        assertThat(descriptions)
                .hasSize(6044)
                .allMatch(description -> !description.isBlank())
                .noneMatch(description -> description.contains("第一批")
                        || description.contains("第二批")
                        || description.contains("待我方验证")
                        || description.contains("验证")
                        || description.contains("fallback")
                        || description.contains("runtime")
                        || description.contains("Content-Type"));
        assertThat(referenceChannelRow(initSql, "RSS:0kami-cn:url:blog.0kami.cn/feed_rss_created.xml"))
                .contains("'0kami''s Blog，提供网络安全类订阅内容。'")
                .contains("\"suggestedAction\":\"进入第二批验证；通过后加入系统 RSS 发现目录。\"");
        assertThat(referenceChannelRow(initSql, "HOTLIST:36kr:hot-ranking"))
                .contains("'36氪的24小时热榜 / 人气榜，展示实时热门内容。'")
                .contains("\"suggestedAction\":\"保留现有热榜渠道");
    }

    @Test
    void platformLogosOnlyUseBundledStaticAssetsAtRuntime() throws Exception {
        String initSql = initSql();

        assertThat(initSql)
                .contains("BEGIN GENERATED PLATFORM LOGO CATALOG")
                .contains("Runtime Logo sources are local static assets")
                .contains("hotspot-platform-logo-catalog-v2")
                .contains("platform-logo-local-fallback-v4")
                .contains("local_catalog")
                .contains("local_default")
                .contains("assets/images/platform-logos/platform-default.svg")
                .doesNotContain("https://icons.folo.is/")
                .doesNotContain("https://avatar.vercel.sh/")
                .doesNotContain("'/favicon.ico'")
                .doesNotContain("official_favicon")
                .doesNotContain("channel.f_icon_source_url")
                .doesNotContain("'folo_domain_icon'")
                .doesNotContain("'folo_text_fallback'")
                .contains("NOT LIKE 'assets/images/platform-logos/%'");
    }

    @Test
    void sourceCategoriesUseTheUnifiedIndustryDictionaryAndRelationTable() throws Exception {
        String channelSql = channelSql();
        String initDataSql = Files.readString(Path.of("sql/inspiration/07_init_data.sql"));

        assertThat(channelSql)
                .contains("Workbook SHA-256: 4e07e8e8e49da48baf88a2647ace8938d62158c371d7bb6aa4fad60980ae1b43")
                .contains("sourceClassification")
                .doesNotContain("tb_inspiration_industry_relation");
        assertThat(initDataSql)
                .contains("tmp_inspiration_source_industry_seed")
                .contains("WITH raw_category AS")
                .contains("{sourceClassification,categoryKeys}")
                .contains("channel.f_meta_json -> 'routeCategories'")
                .contains("{rsshubMetadata,categories}")
                .contains("'source'")
                .contains("'platform'")
                .contains("'channel'")
                .contains("source-catalog-classification-v1")
                .doesNotContain("f_subscription_type_keys")
                .doesNotContain("WHEN 'anime' THEN 'game'")
                .doesNotContain("游戏动漫");
    }

    @Test
    void hotlistSamplesUseRankingCollectorsAndHaveExplicitPrimaryBoards() throws Exception {
        String initSql = initSql();

        assertSoftly(softly -> Set.of(
                "36kr-hot-ranking",
                "thepaper-hot",
                "sspai-hot",
                "tieba-hot",
                "nowcoder-hot",
                "hupu-hot-posts",
                "juejin-hot",
                "wallstreetcn-hot",
                "toutiao-hot",
                "ifeng-hot",
                "iqiyi-hot-ranklist",
                "baidu-hot-search",
                "qq-news-hot",
                "qqvideo-hot-search",
                "coolapk-hot",
                "ithome-hot",
                "chongbuluo-hot",
                "douban-movie-chart",
                "steam-player-stats",
                "producthunt-hot-feed",
                "linuxdo-hot-feed",
                "cls-hot",
                "douyin-hot",
                "kuaishou-hot",
                "xueqiu-hot-posts",
                "weibo-hot",
                "bilibili-hot",
                "zhihu-hot",
                "hacker-news",
                "github-trending",
                "51cto-recommend",
                "csdn-hot",
                "woshipm-hot",
                "smzdm-hot",
                "quark-hot",
                "weread-rising",
                "dgtle-hot",
                "sina-news-ranking",
                "sina-hot",
                "guokr-hot",
                "newsmth-hot",
                "jianshu-hot",
                "netease-music-new-songs",
                "netease-news-hot",
                "acfun-ranking",
                "hellogithub-ranking",
                "nga-hot"
        ).forEach(channelKey -> softly.assertThat(channelRow(initSql, channelKey))
                .as(channelKey)
                .containsPattern("'(?:custom|rss)', true, (?:true|false), 'executable_channel', true")
                .contains("'always'")));

        assertSoftly(softly -> Set.of(
                "bilibili-ranking",
                "weibo-news",
                "bilibili-hot-search",
                "nowcoder-hot-subjects",
                "juejin-weekly-trending",
                "douban-hot-movies",
                "douban-group-curated"
        ).forEach(channelKey -> softly.assertThat(channelRow(initSql, channelKey))
                .as(channelKey)
                .containsPattern("'(?:custom|rss)', true, (?:true|false), 'executable_channel', false")
                .contains("'always'")));
        assertThat(initSql)
                .doesNotContain("'hotlist', 'ranking', 'executable_channel', true, NULL, 'none', NULL,\n"
                        + "        true, true, 'always', 'rss'");
    }

    @Test
    void hotlistValidationSamplesMapToStableWorkbookInventoryKeys() throws Exception {
        String initSql = initSql();

        assertThat(initSql)
                .contains("'validationInventoryKey', 'HOTLIST:weibo:hot-search'")
                .contains("'validationInventoryKey', 'HOTLIST:weibo:news'")
                .contains("'validationInventoryKey', 'HOTLIST:bilibili:popular-video'")
                .contains("'validationInventoryKey', 'HOTLIST:bilibili:video-ranking'")
                .contains("'validationInventoryKey', 'HOTLIST:zhihu:hot-list'")
                .contains("'validationInventoryKey', 'HOTLIST:hackernews:hackernews'")
                .contains("'validationInventoryKey', 'HOTLIST:github:trending-repositories'")
                .contains("'validationInventoryKey', 'HOTLIST:36kr:hot-ranking'")
                .contains("'validationInventoryKey', 'HOTLIST:thepaper:thepaper'")
                .contains("'validationInventoryKey', 'HOTLIST:sspai:sspai'")
                .contains("'validationInventoryKey', 'HOTLIST:tieba:tieba'")
                .contains("'validationInventoryKey', 'HOTLIST:nowcoder:nowcoder'")
                .contains("'validationInventoryKey', 'HOTLIST:hupu:hot-posts'")
                .contains("'validationInventoryKey', 'HOTLIST:juejin:juejin'")
                .contains("'validationInventoryKey', 'HOTLIST:wallstreetcn:hot-ranking'")
                .contains("'validationInventoryKey', 'HOTLIST:toutiao:toutiao'")
                .contains("'validationInventoryKey', 'HOTLIST:ifeng:ifeng'")
                .contains("'validationInventoryKey', 'HOTLIST:bilibili:hot-search'")
                .contains("'validationInventoryKey', 'HOTLIST:iqiyi:iqiyi-hot-ranklist'")
                .contains("'validationInventoryKey', 'HOTLIST:baidu:hot-search'")
                .contains("'validationInventoryKey', 'HOTLIST:qq-news:hot-list'")
                .contains("'validationInventoryKey', 'HOTLIST:qqvideo:qqvideo-tv-hotsearch'")
                .contains("'validationInventoryKey', 'HOTLIST:coolapk:coolapk'")
                .contains("'validationInventoryKey', 'HOTLIST:ithome:ithome'")
                .contains("'validationInventoryKey', 'HOTLIST:chongbuluo:chongbuluo-hot'")
                .contains("'validationInventoryKey', 'HOTLIST:douban:popular-movies'")
                .contains("'validationInventoryKey', 'HOTLIST:steam:steam'")
                .contains("'validationInventoryKey', 'HOTLIST:buzzing-cc:product-hunt-热门'")
                .contains("'validationInventoryKey', 'HOTLIST:linuxdo:linux-do-热门话题'")
                .contains("'validationInventoryKey', 'HOTLIST:cls:hot-ranking'")
                .contains("'validationInventoryKey', 'HOTLIST:douyin:douyin'")
                .contains("'validationInventoryKey', 'HOTLIST:kuaishou:kuaishou'")
                .contains("'validationInventoryKey', 'HOTLIST:xueqiu:hot-stock'")
                .contains("'validationInventoryKey', 'HOTLIST:51cto:recommended'")
                .contains("'validationInventoryKey', 'HOTLIST:csdn:csdn'")
                .contains("'validationInventoryKey', 'HOTLIST:woshipm:woshipm'")
                .contains("'validationInventoryKey', 'HOTLIST:smzdm:smzdm'")
                .contains("'validationInventoryKey', 'HOTLIST:quark:quark'")
                .contains("'validationInventoryKey', 'HOTLIST:weread:weread'")
                .contains("'validationInventoryKey', 'HOTLIST:dgtle:dgtle'")
                .contains("'validationInventoryKey', 'HOTLIST:sina-news:sina-news'")
                .contains("'validationInventoryKey', 'HOTLIST:sina:sina'")
                .contains("'validationInventoryKey', 'HOTLIST:guokr:guokr'")
                .contains("'validationInventoryKey', 'HOTLIST:newsmth:newsmth'")
                .contains("'validationInventoryKey', 'HOTLIST:nowcoder:nowcoder-hots-type'")
                .contains("'validationInventoryKey', 'HOTLIST:juejin:juejin-trending-category-type'")
                .contains("'validationInventoryKey', 'HOTLIST:jianshu:jianshu'")
                .contains("'validationInventoryKey', 'HOTLIST:netease-music:netease-music'")
                .contains("'validationInventoryKey', 'HOTLIST:netease-news:hot-list'")
                .contains("'validationInventoryKey', 'HOTLIST:douban:douban'")
                .contains("'validationInventoryKey', 'HOTLIST:douban:group-curated'")
                .contains("'validationInventoryKey', 'HOTLIST:xueqiu:hot-posts'")
                .contains("'validationInventoryKey', 'HOTLIST:acfun:acfun'")
                .contains("'validationInventoryKey', 'HOTLIST:hellogithub:repository-ranking'")
                .contains("'validationInventoryKey', 'HOTLIST:nga:ngabbs'")
                .contains("\"HOTLIST:ithome:ithome-ranking-type\"")
                .contains("\"HOTLIST:linuxdo:linuxdo\"")
                .contains("\"HOTLIST:smzdm:smzdm-haowen-1\"")
                .contains("\"HOTLIST:tieba:baidutieba\"")
                .contains("\"HOTLIST:coolapk:coolapk-hot-type-period\"")
                .contains("\"HOTLIST:hackernews:hacker-news\"")
                .contains("\"HOTLIST:hackernews:hackernews-section-type-user\"");
    }

    @Test
    void activeCoverageGapChannelsHaveExecutableRuntimeConfigurations() throws Exception {
        String initSql = initSql();

        assertSoftly(softly -> Set.of(
                "51cto-recommend",
                "csdn-hot",
                "woshipm-hot",
                "smzdm-hot",
                "quark-hot",
                "weread-rising",
                "dgtle-hot",
                "sina-news-ranking",
                "sina-hot",
                "guokr-hot",
                "newsmth-hot",
                "nowcoder-hot-subjects",
                "juejin-weekly-trending",
                "jianshu-hot",
                "netease-music-new-songs",
                "netease-news-hot",
                "douban-hot-movies",
                "douban-group-curated",
                "xueqiu-hot-posts",
                "acfun-ranking",
                "hellogithub-ranking",
                "nga-hot"
        ).forEach(channelKey -> softly.assertThat(channelRow(initSql, channelKey))
                .as(channelKey)
                .containsPattern("'(?:custom|rss)', true, (?:true|false), 'executable_channel'")
                .contains("'always'")));

        assertThat(channelRow(initSql, "51cto-recommend"))
                .contains("\"signatureType\":\"51cto\"")
                .contains("\"signatureCaptureName\":\"sessionValue\"")
                .doesNotContain("\"token\":\"{capture.")
                .contains("\"httpSequence\"");
        assertThat(channelRow(initSql, "sina-news-ranking"))
                .contains("\"bodyPrefixRegex\"")
                .contains("{todayYmd}");
        assertThat(channelRow(initSql, "juejin-weekly-trending"))
                .contains("\"method\":\"POST\"")
                .contains("\"sort_type\":7");
        assertThat(channelRow(initSql, "xueqiu-hot-posts"))
                .contains("'adapter', 'rss_hotlist_adapter'")
                .contains("xueqiu.com/hots/topic/rss")
                .contains("\"rankingOrder\":\"feed_order\"");
    }

    @Test
    void publicJsonHotlistSamplesUseExecutableEndpointsAndConcreteParserPaths() throws Exception {
        String initSql = initSql();

        assertThat(channelRow(initSql, "36kr-hot-ranking"))
                .contains("gateway.36kr.com/api/mis/nav/home/nav/rank/hot")
                .contains("\"method\":\"POST\"")
                .contains("\"itemsPath\":\"data.hotRankList\"");
        assertThat(channelRow(initSql, "thepaper-hot"))
                .contains("cache.thepaper.cn/contentapi/wwwIndex/rightSidebar")
                .contains("\"itemsPath\":\"data.hotNews\"");
        assertThat(channelRow(initSql, "sspai-hot"))
                .contains("sspai.com/api/v1/article/tag/page/get")
                .contains("\"itemsPath\":\"data\"");
        assertThat(channelRow(initSql, "tieba-hot"))
                .contains("tieba.baidu.com/hottopic/browse/topicList")
                .contains("\"itemsPath\":\"data.bang_topic.topic_list\"");
        assertThat(channelRow(initSql, "nowcoder-hot"))
                .contains("gw-c.nowcoder.com/api/sparta/hot-search/top-hot-pc")
                .contains("\"itemsPath\":\"data.result\"");
        assertThat(channelRow(initSql, "hupu-hot-posts"))
                .contains("m.hupu.com/api/v2/bbs/topicThreads?topicId=1&page=1")
                .contains("\"itemsPath\":\"data.topicThreads\"");
        assertThat(channelRow(initSql, "juejin-hot"))
                .contains("api.juejin.cn/content_api/v1/content/article_rank")
                .contains("\"itemsPath\":\"data\"");
        assertThat(channelRow(initSql, "wallstreetcn-hot"))
                .contains("api-one.wallstcn.com/apiv1/content/articles/hot?period=all")
                .contains("\"itemsPath\":\"data.day_items\"");
        assertThat(channelRow(initSql, "toutiao-hot"))
                .contains("toutiao.com/hot-event/hot-board")
                .contains("\"itemsPath\":\"data\"");
        assertThat(channelRow(initSql, "ifeng-hot"))
                .contains("\"apiUrl\":\"https://www.ifeng.com/\"")
                .contains("\"itemsPath\":\"hotNews1\"");
        assertThat(channelRow(initSql, "bilibili-hot-search"))
                .contains("s.search.bilibili.com/main/hotword")
                .contains("\"itemsPath\":\"list\"");
        assertThat(channelRow(initSql, "iqiyi-hot-ranklist"))
                .contains("mesh.if.iqiyi.com/portal/lw/v7/channel/card/videoTab")
                .contains("\"itemsPath\":\"items[0].video[0].data\"");
        assertThat(channelRow(initSql, "baidu-hot-search"))
                .contains("top.baidu.com/api/board?platform=wise&tab=realtime")
                .contains("\"itemsPath\":\"data.cards[0].content[0].content\"");
        assertThat(channelRow(initSql, "qq-news-hot"))
                .contains("r.inews.qq.com/gw/event/hot_ranking_list")
                .contains("\"itemsPath\":\"idlist[0].newslist\"");
        assertThat(channelRow(initSql, "qqvideo-hot-search"))
                .contains("pbaccess.video.qq.com/trpc.vector_layout.page_view.PageService/getCard")
                .contains("\"method\":\"POST\"")
                .contains("\"itemsPath\":\"data.card.children_list.list.cards\"");
        assertThat(channelRow(initSql, "coolapk-hot"))
                .contains("api.coolapk.com/v6/page/dataList")
                .contains("\"signatureStrategy\":\"coolapk_app_token\"")
                .contains("\"itemsPath\":\"data\"");
    }

    @Test
    void htmlHotlistSamplesUseConcretePagesAndSelectors() throws Exception {
        String initSql = initSql();

        assertThat(channelRow(initSql, "ithome-hot"))
                .contains("m.ithome.com/rankm/")
                .contains("\"itemSelector\":\".rank-box .placeholder\"");
        assertThat(channelRow(initSql, "chongbuluo-hot"))
                .contains("forum.php?mod=guide&view=hot")
                .contains("\"itemSelector\":\".bmw table tr\"");
        assertThat(channelRow(initSql, "douban-movie-chart"))
                .contains("movie.douban.com/chart/")
                .contains("\"itemSelector\":\".article tr.item\"");
        assertThat(channelRow(initSql, "steam-player-stats"))
                .contains("store.steampowered.com/stats/stats/")
                .contains("\"itemSelector\":\"tr.player_count_row\"");
    }

    @Test
    void adapterHotlistSamplesDeclareExecutableRuntimeContracts() throws Exception {
        String initSql = initSql();

        assertThat(channelRow(initSql, "producthunt-hot-feed"))
                .contains("'adapter', 'rss_hotlist_adapter'")
                .contains("\"feedKind\":\"hotlist\"")
                .contains("\"rankingOrder\":\"feed_order\"")
                .contains("\"snapshotMode\":\"full\"");
        assertThat(channelRow(initSql, "linuxdo-hot-feed"))
                .contains("'adapter', 'rss_hotlist_adapter'")
                .contains("linuxdorss.longpink.com/top.xml");
        assertThat(channelRow(initSql, "cls-hot"))
                .contains("'adapter', 'cls_hot'")
                .contains("\"signatureType\":\"cls\"");
        assertThat(channelRow(initSql, "douyin-hot"))
                .contains("'adapter', 'douyin_hot'")
                .contains("\"captureCookies\":true")
                .contains("\"itemsPath\":\"data.word_list\"");
        assertThat(channelRow(initSql, "kuaishou-hot"))
                .contains("'adapter', 'kuaishou_hot'")
                .contains("visionHotRank")
                .contains("\"itemPathTemplate\"");
        assertThat(channelRow(initSql, "xueqiu-hot-stock"))
                .contains("'adapter', 'xueqiu_hotstock'")
                .contains("stock.xueqiu.com/v5/stock/hot_stock/list.json")
                .contains("\"preflight\"");
        assertThat(channelRow(initSql, "xueqiu-hot-posts"))
                .contains("'adapter', 'rss_hotlist_adapter'")
                .contains("xueqiu.com/hots/topic/rss")
                .contains("\"snapshotMode\":\"full\"");
    }

    @Test
    void newsNowMissingChannelsAreAssignedByProductCapabilityInsteadOfTransportProtocol() throws Exception {
        String initSql = initSql();
        Map<String, String> subscriptionChannels = Map.ofEntries(
                Map.entry("v2ex-share", "'json', 'adapter', 'json_multi_source_adapter'"),
                Map.entry("mktnews-flash", "'json', 'json', 'generic_json'"),
                Map.entry("wallstreetcn-quick", "'json', 'json', 'generic_json'"),
                Map.entry("wallstreetcn-news", "'json', 'json', 'generic_json'"),
                Map.entry("36kr-quick", "'html', 'html', 'generic_html'"),
                Map.entry("dongqiudi-headline", "'json', 'json', 'generic_json'"),
                Map.entry("sputniknewscn-latest", "'rss', 'rss', 'generic_rss'"),
                Map.entry("cankaoxiaoxi-latest", "'json', 'adapter', 'json_multi_source_adapter'"),
                Map.entry("cls-telegraph", "'json', 'json', 'generic_json'"),
                Map.entry("cls-depth", "'json', 'json', 'generic_json'"),
                Map.entry("gelonghui-events", "'html', 'html', 'generic_html'"),
                Map.entry("fastbull-express", "'html', 'html', 'generic_html'"),
                Map.entry("fastbull-news", "'html', 'html', 'generic_html'"),
                Map.entry("kaopu-news", "'html', 'html', 'generic_html'"),
                Map.entry("jin10-flash", "'json', 'json', 'generic_json'")
        );

        assertSoftly(softly -> subscriptionChannels.forEach((channelKey, runtimeContract) -> softly
                .assertThat(newsNowChannelSeedRow(initSql, channelKey))
                .as(channelKey)
                .contains(runtimeContract)));

        String newsNowBlock = newsNowBlock(initSql);
        assertThat(newsNowBlock)
                .contains("false,\n    true,\n    'executable_channel'")
                .contains("true,\n    true,\n    'on_follow'")
                .contains("'active',\n    'allowed'")
                .contains("CREATE TEMP TABLE tmp_newsnow_subscription_validation_seed")
                .contains("'validationStatus', validation.f_validation_status")
                .contains("'validationEnvironment', 'production-fetch-runtime-v2'")
                .contains("'runtimeEvidence', jsonb_build_object(")
                .contains("'diagnosticLabels', jsonb_build_array('live_probe_evidence')")
                .contains("'channelKind', 'subscription'");
        assertThat(channelRow(initSql, "steam-player-stats"))
                .contains("'custom', true, false, 'executable_channel', true")
                .contains("'always', 'html', 'generic_html'");
        assertThat(initSql)
                .contains("\"seedValidationSample\":true")
                .contains("\"validationStatus\":\"PASS\"")
                .contains("\"reasonCode\":\"builtin_runtime_configuration_verified\"")
                .contains("CREATE TEMP TABLE tmp_newsnow_existing_channel_attribution_seed")
                .contains("('steam', 'steam-player-stats')")
                .contains("('zaobao', 'catalog-rss-zaobao-url-plink-anyfeeder-com-zaobao-realtime-china-aa02b5177059')")
                .contains("('zaobao', 'catalog-rss-zaobao-url-plink-anyfeeder-com-zaobao-realtime-world-89a1ed06d488')")
                .contains("'{newsNowCoverage}'");
    }

    @Test
    void newsNowSupplementUsesExecutableMultiSourceSignedAndScriptPayloadContracts() throws Exception {
        String initSql = initSql();

        assertThat(newsNowChannelSeedRow(initSql, "v2ex-share"))
                .contains("\"sources\"")
                .contains("feed/create.json")
                .contains("feed/ideas.json")
                .contains("feed/programmer.json")
                .contains("feed/share.json");
        assertThat(newsNowChannelSeedRow(initSql, "cankaoxiaoxi-latest"))
                .contains("json/channel/zhongguo/list.json")
                .contains("json/channel/guandian/list.json")
                .contains("json/channel/gj/list.json");
        assertThat(newsNowChannelSeedRow(initSql, "cls-telegraph"))
                .contains("\"signatureType\":\"cls\"")
                .contains("\"last_time\":\"{nowSeconds}\"")
                .contains("\"mobileUrlPath\":\"shareurl\"");
        assertThat(newsNowChannelSeedRow(initSql, "cls-depth"))
                .contains("\"signatureType\":\"cls\"")
                .contains("\"itemsPath\":\"data.depth_list\"")
                .contains("\"mobileUrlPath\":\"shareurl\"");
        assertThat(newsNowChannelSeedRow(initSql, "jin10-flash"))
                .contains("flash_newest.js?t={nowMillis}")
                .contains("\"bodyPrefixRegex\"")
                .contains("\"bodySuffixRegex\"");
        assertThat(newsNowChannelSeedRow(initSql, "fastbull-news"))
                .contains("\"summarySelector\":\".abstract, .desc\"");
    }

    @Test
    void newlyVerifiedCoverageGapsUseGenericRuntimeAndRestrictedSourcesAreExcluded() throws Exception {
        String initSql = initSql();

        assertThat(referenceChannelRow(initSql, "HOTLIST:baidu:tv-ranking"))
                .contains("'html', true, false, 'executable_channel'")
                .contains("'html', 'generic_html'")
                .contains("top.baidu.com/board?tab=teleplay")
                .contains("\"itemSelector\":\"main [class*=''category-wrap_'']\"");
        assertThat(referenceChannelRow(initSql, "HOTLIST:autohome:article-ranking"))
                .contains("'json', true, false, 'executable_channel'")
                .contains("'json', 'generic_json'")
                .contains("content.api.autohome.com.cn/pc/rank/list?size=50&ranktype=3")
                .contains("\"itemsPath\":\"result\"")
                .contains("\"diagnosticLabels\":[\"runtime_configuration_verified\"]")
                .contains("\"status\":\"PASS\",\"sourceStatus\":\"REQUIRES_CONFIGURATION\"")
                .contains("\"schemaVersion\":\"builtin-runtime-evidence-v1\"")
                .doesNotContain("\"diagnosticLabels\":[\"runtime_configuration_required\"]");
        assertThat(referenceChannelRow(initSql, "HOTLIST:autohome:video-ranking"))
                .contains("content.api.autohome.com.cn/pc/rank/list?size=50&ranktype=2")
                .contains("\"itemsPath\":\"result\"");
        assertThat(referenceChannelRow(initSql, "HOTLIST:kugou:music-ranking"))
                .contains("'html', true, false, 'executable_channel'")
                .contains("'html', 'generic_html'")
                .contains("www.kugou.com/yy/rank/home")
                .contains("\"itemSelector\":\".pc_temp_songlist > ul > li[data-eid]\"");

        assertThat(referenceChannelRow(initSql, "HOTLIST:fishpi:fishpi")).isEmpty();
        assertThat(referenceChannelRow(initSql, "HOTLIST:dongchedi:hot-search")).isEmpty();
    }

    @Test
    void rssSamplesCoverFixedFeedsTemplatesAndTemplateInstance() throws Exception {
        String initSql = initSql();
        String referenceCatalogSql = initSql.substring(
                0,
                initSql.indexOf("-- BEGIN GENERATED FOLO RSSHUB ROUTE CATALOG")
        );

        assertSoftly(softly -> Set.of(
                "techcrunch-rss",
                "36kr-rss",
                "sspai-rss",
                "github-blog-rss"
        ).forEach(channelKey -> softly.assertThat(channelRow(initSql, channelKey))
                .as(channelKey)
                .contains("'rss', false, true, 'executable_channel'")
                .contains("'on_follow', 'rss', 'generic_rss'")));

        assertThat(channelRow(initSql, "bilibili-user-rss-template"))
                .contains("'account_template'")
                .contains("'manual', 'rss'");
        assertThat(initSql)
                .contains("UPDATE tb_inspiration_channel target\n"
                        + "SET f_template_schema_json = seed.f_template_schema_json")
                .contains("WHERE target.f_channel_key = 'bilibili-user-rss-template'")
                .contains("f_config_hash = encode(sha256(convert_to(seed.f_config_json::text, 'UTF8')), 'hex')");
        assertThat(channelRow(initSql, "github-releases-rss-template"))
                .contains("'route_template'")
                .contains("'v1'");
        assertThat(initSql)
                .doesNotContain("'github-openai-python-releases'")
                .contains("'validationInventoryKey', 'RSS:bilibili:/bilibili/user/dynamic/:uid/:routeparams?'")
                .contains("'validationInventoryKey', 'RSS:github:template:github:releases'")
                .contains("'validationInventoryKey', 'RSS:youtube:/youtube/channel/:id/:routeparams?'");
        assertThat(referenceCatalogSql.lines()
                .filter(line -> line.contains("\"reasonCode\":\"template_instance_parameters_required\""))
                .toList())
                .hasSize(1183)
                .allMatch(line -> !line.contains("'executable_channel'"));
    }

    @Test
    void foloRsshubCatalogKeepsEveryRouteAndItsParameterGuidance() throws Exception {
        String initSql = initSql();
        String generatedCatalog = initSql.substring(
                initSql.indexOf("-- BEGIN GENERATED FOLO RSSHUB ROUTE CATALOG")
        );

        assertThat(generatedCatalog)
                .contains("-- Folo-compatible RSSHub catalog: 1680 namespaces, 3251 routes.")
                .contains("-- BEGIN GENERATED FOLO RSSHUB ROUTE CATALOG\n"
                        + "-- Generated by tools/hotspot-folo-rsshub-seed-generator.mjs.")
                .contains("BEGIN;")
                .contains("COMMIT;\n-- END GENERATED FOLO RSSHUB ROUTE CATALOG")
                .contains("'rsshub-wechat-wechat-ce-id-a93e10c2456b'")
                .contains("\"title\":\"公众号 ID\"")
                .contains("\"example\":\"595a5b14d7164e53908f1606\"")
                .contains("\"label\":\"CareerEngine\"")
                .contains("\"url\":\"https://search.careerengine.us/\"")
                .contains("\"routeTemplate\":\"/wechat/ce/:id\"")
                .contains("\"maintainers\":[\"HenryQW\"]")
                .contains("'weread', 'rsshub-qq-qq-weread-category-92d5d5a3264d'")
                .contains("'weread', '/qq/weread/:category', "
                        + "'rsshub-top-top50-878b5fee985e'")
                .contains("'weread', '/qq/weread/:category', "
                        + "'rsshub-top-top50-328e3ff1f972'")
                .contains("\"routeTemplate\":\"/qq/weread/:category\"")
                .contains("打开微信读书对应的分类或榜单页面")
                .contains("'wechat', '/tophub/:id', "
                        + "'folo-rsshub-24h-23b2f8f7eff5'")
                .contains("\"routeParameterKeys\":[\"readable\"")
                .contains("\"transport\":\"routeParams\"")
                .contains("\"requiredConfigKeys\":[\"TWITTER_AUTH_TOKEN\"]")
                .contains("\"normalizedRouteTemplate\":\"/ifeng/news/:wildcard{.+}?\"")
                .contains("\"normalizedRouteTemplate\":\"/genossenschaften/:wildcard{.+}?\"")
                .contains("\"normalizedRouteTemplate\":\"/wohnnet/:category/:region/:wildcard{.+}?\"")
                .contains("\"normalizedRouteTemplate\":\"/dut/:wildcard{.+}?/:wildcard2{.+}?\"")
                .contains("\"normalizedRouteTemplate\":\"/microsoft/mcr/product/:wildcard{.+}?\"")
                .contains("\"originalRouteTemplate\":\"/microsoft/mcr/product/*\"")
                .contains("\"wildcard\":{\"type\":\"string\",\"minLength\":0,\"title\":\"产品路径\"")
                .contains("填写 mcr.microsoft.com 域名后的产品仓库路径")
                .contains("\"routeTemplate\":\"/bilibili/link/news/:product\"")
                .contains("\"product\":{\"type\":\"string\",\"minLength\":1,\"title\":\"公告分类\"")
                .contains("按路由说明填写公告分类代码")
                .contains("\"routeTemplate\":\"/21caijing/channel/:name{.+}?\"")
                .contains("\"name\":{\"type\":\"string\",\"minLength\":0,\"title\":\"分类\"")
                .contains("\"title\":\"出发站\"")
                .contains("\"title\":\"到达站\"")
                .contains("\"title\":\"专业 ID\"")
                .contains("\"title\":\"学校 ID\"")
                .doesNotContain("\"title\":\"订阅参数\"")
                .doesNotContain("\"placeholder\":\"请输入订阅参数\"")
                .doesNotContain("\"label\":\"查看 RSSHub 路由说明\"")
                .contains("CREATE TEMP TABLE tmp_folo_rsshub_route_merge")
                .contains("duplicate.f_config_json #>> '{rsshubMetadata,originalRouteTemplate}'")
                .contains("SET f_subscription_enabled = true,\n"
                        + "    f_template_version = duplicate.f_template_version")
                .contains("f_template_schema_json = duplicate.f_template_schema_json")
                .contains("SET f_template_channel_id = merge.f_keeper_channel_id")
                .doesNotContain("UPDATE tb_inspiration_user_follow user_follow")
                .contains("DELETE FROM tb_inspiration_channel duplicate");

        assertThat(channelRow(
                generatedCatalog,
                "rsshub-qq-qq-weread-category-92d5d5a3264d"
        )).doesNotContain("打开腾讯网对应的分类或榜单页面");

        assertThat(generatedCatalog.lines()
                .filter(line -> line.contains("\"generatedFoloRsshubCatalog\":true")
                        && line.contains("'executable_channel'"))
                .count()).isEqualTo(970);
        assertThat(generatedCatalog.lines()
                .filter(line -> line.contains("\"generatedFoloRsshubCatalog\":true")
                        && line.contains("'route_template'"))
                .count()).isEqualTo(2281);
    }

    @Test
    void foloCatalogInstantiatesEveryFoloExecutableChannel() throws Exception {
        String initSql = initSql();
        String coverage = Files.readString(Path.of(
                "docs/product-planning/data/hotspot-reference-coverage/"
                        + "folo-channel-coverage.generated.json"
        ));

        assertThat(initSql)
                .contains("-- Folo executable catalog: 155 RSSHub instances, 169 direct feeds.")
                .contains("-- RSSHub usable top-feed catalog: 1203 additional executable instances.")
                .contains("CREATE TEMP TABLE tmp_folo_instance_channel_seed")
                .contains("CREATE TEMP TABLE tmp_folo_direct_channel_seed")
                .contains("'rsshub-catalog-2026-07-18'")
                .contains("\"foloCatalog\"")
                .contains("\"requiredConfigKeys\":[\"TWITTER_AUTH_TOKEN\"]")
                .contains("\"requiredConfigKeys\":[\"GITHUB_ACCESS_TOKEN\"]")
                .contains("\"requiredConfigKeys\":[\"PIXIV_REFRESHTOKEN\"]")
                .contains("\"requiredConfigKeys\":[\"SMZDM_COOKIE\"]")
                .contains("\"optionalConfigKeys\":[\"BILIBILI_COOKIE_*\"]")
                .contains("\"generatedRsshubTopFeedCatalog\":true")
                .doesNotContain("系统已验证收录的直连 Feed")
                .contains("'validationStatus', 'PROVIDER_RUNTIME_REQUIRED'")
                .contains("-- 先清理上一版扩展目录实例；基础清单中已归属到正确平台的 RSSHub 渠道继续保留。")
                .contains("COALESCE(platform.f_meta_json ->> 'generatedFoloRsshubCatalog', 'false') = 'true'")
                .contains("\"route\":\"/apnews/topics/apf-topnews\"")
                .contains("\"route\":\"/gov/stats/sj/zxfb\"")
                .contains("\"route\":\"/cnbeta\"");
        assertThat(coverage)
                .contains("\"sourceEntries\": 337")
                .contains("\"sourceRsshubEntries\": 153")
                .contains("\"executableRsshubInstances\": 155")
                .contains("\"executableDirectFeeds\": 169")
                .contains("\"replacementMappings\": 6")
                .contains("\"unrecoverableStaleFeeds\": 8")
                .contains("\"unresolvedRsshubEntries\": 0")
                .contains("\"logicallyCoveredEntries\": 328")
                .contains("\"usableUniqueTopFeeds\": 1556")
                .contains("\"importedTopFeeds\": 1203")
                .contains("\"skippedFoloFixedInstances\": 76")
                .contains("\"unresolvedTopFeeds\": 7")
                .contains("\"url\": \"https://gapis.money/rss.xml\"");
    }

    @Test
    void publicRankingFeedsAreDualCapabilityHotlistsWithoutNameBasedGuessing() throws Exception {
        String initSql = initSql();

        assertThat(initSql)
                .contains("CREATE TEMP TABLE tmp_folo_hotlist_capability_seed")
                .contains("Public hotlist Feed policy incomplete: seeds=%, eligible=%, matched=%")
                .contains("policy_seed_count <> 68")
                .contains("'public-ranking-feed-v1'")
                .contains("普通时间流 RSS 不做名称推断")
                .contains("f_collect_policy = 'always'")
                .contains("f_collect_mode = 'adapter'")
                .contains("f_adapter_code = 'rss_hotlist_adapter'")
                .contains("f_hotlist_enabled = true")
                .contains("f_subscription_enabled = true")
                .contains("channel.f_config_json ->> 'route' = seed.f_source_identity")
                .contains("channel.f_source_url_hash = seed.f_source_identity");

        assertSoftly(softly -> {
            softly.assertThat(initSql).contains("'/apnews/topics/apf-topnews'");
            softly.assertThat(initSql).contains("'/apnews/topics/trending-news'");
            softly.assertThat(initSql).contains("'/reuters/world'");
            softly.assertThat(initSql).contains("'/mittrchina/hot'");
            softly.assertThat(initSql).contains("'/infzm/hot'");
            softly.assertThat(initSql).contains("'/readhub'");
            softly.assertThat(initSql).contains("'/mydrivers/rank'");
            softly.assertThat(initSql).contains("'/qianzhan/analyst/rank/week'");
            softly.assertThat(initSql).contains("'/gelonghui/hot-article'");
            softly.assertThat(initSql).contains("'/stcn/article/rank/yw'");
            softly.assertThat(initSql).contains("'/hk01/hot'");
            softly.assertThat(initSql).contains("'/wabei/hot-recommend'");
            softly.assertThat(initSql).contains("'/dev.to/guides'");
            softly.assertThat(initSql).contains("'/juejin/trending/frontend/weekly'");
            softly.assertThat(initSql).contains("'/coolapk/hot/scb/weekly'");
            softly.assertThat(initSql).contains("'/douban/book/rank'");
            softly.assertThat(initSql).contains("'/qq/weread/hot_search'");
            softly.assertThat(initSql).contains("https://cbc.ca/cmlink/rss-topstories");
            softly.assertThat(initSql).contains("https://feeds.breakingnews.ie/bntopstories");
            softly.assertThat(initSql).contains("https://japantimes.co.jp/feed/topstories/");
            softly.assertThat(initSql).contains("https://feeds.feedburner.com/ndtvnews-top-stories");
            softly.assertThat(initSql).contains("https://news.yahoo.com/rss/mostviewed");
            softly.assertThat(initSql).contains("https://news.google.com/rss");
            softly.assertThat(initSql).contains(
                    "https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml"
            );
        });

        assertThat(initSql)
                .doesNotContain("'/spotify/top/artists', 'public_")
                .doesNotContain("'/spotify/top/tracks', 'public_")
                .doesNotContain("'/douban/people/180457410/status', 'public_")
                .doesNotContain("'/91porn/cn_CN', 'public_")
                .doesNotContain("'/xueqiu/hots', 'public_")
                .doesNotContain("('rsshub_route', '/css-tricks/popular', 'public_")
                .doesNotContain("('rsshub_route', '/finology/most-viewed', 'public_")
                .doesNotContain("('rsshub_route', '/zhubai/top20', 'public_")
                .doesNotContain("('rsshub_route', '/pixiv/ranking/day', 'public_")
                .doesNotContain("('rsshub_route', '/pixiv/ranking/week', 'public_")
                .doesNotContain("('rsshub_route', '/zcool/top/design', 'public_")
                .doesNotContain("('rsshub_route', '/github/trending/daily/any', 'public_")
                .doesNotContain("('rsshub_route', '/github/trending/weekly/any', 'public_")
                .doesNotContain("('rsshub_route', '/smzdm/ranking/pinlei/11/3', 'public_")
                .doesNotContain("('rsshub_route', '/smzdm/ranking/pinlei/11/24', 'public_");
    }

    @Test
    void subscriptionParametersHaveCompleteChineseGuidanceAndConsistentRequiredRules() throws Exception {
        String initSql = initSql();
        String bridgeSnapshot = Files.readString(Path.of(
                "docs/product-planning/data/hotspot-reference-coverage/"
                        + "rss-bridge-parameters.snapshot.json"
        ));

        assertThat(initSql)
                .doesNotContain("buaaString.raw")
                .doesNotContain("RSS:bilibili:/bilibili/user/dynamic/:uid\"")
                .doesNotContain("\"routeTemplate\":\"/dut/*/*\"")
                .doesNotContain("\"routeTemplate\":\"/genossenschaften*\"")
                .doesNotContain("\"routeTemplate\":\"/microsoft/mcr/product/*\"")
                .doesNotContain("\"title\":\"订阅参数\"")
                .doesNotContain("\"placeholder\":\"请输入订阅参数\"")
                .contains("RSS:bilibili:/bilibili/user/dynamic/:uid/:routeparams?")
                .contains("\"routeTemplate\":\"/dut/:wildcard{.+}?/:wildcard2{.+}?\"")
                .contains("\"routeTemplate\":\"/genossenschaften/:wildcard{.+}?\"")
                .contains("\"routeTemplate\":\"/microsoft/mcr/product/:wildcard{.+}?\"");
        assertThat(bridgeSnapshot)
                .contains("\"bridgeCount\": 501")
                .contains("\"contextCount\": 669")
                .contains("\"parameterCount\": 1174")
                .contains("\"parseErrors\": []");

        List<String> violations = new ArrayList<>();
        int parameterCount = 0;
        for (JsonNode schema : parameterSchemas(initSql)) {
            Set<String> required = new HashSet<>();
            schema.path("required").forEach(node -> required.add(node.asText()));
            var fields = schema.path("properties").fields();
            while (fields.hasNext()) {
                var field = fields.next();
                parameterCount++;
                String key = field.getKey();
                JsonNode parameter = field.getValue();
                String title = parameter.path("title").asText().trim();
                String description = parameter.path("description").asText().trim();
                String placeholder = parameter.path("placeholder").asText().trim();
                int expectedMinLength = required.contains(key) ? 1 : 0;
                int actualMinLength = parameter.path("minLength").asInt(-1);
                if (title.isEmpty() || !title.matches(".*[\\u3400-\\u9FFF].*")) {
                    violations.add(key + ": 参数标题必须是非空中文");
                }
                if (description.isEmpty()) {
                    violations.add(key + ": 参数填写说明不能为空");
                }
                if (placeholder.isEmpty()) {
                    violations.add(key + ": 参数 placeholder 不能为空");
                }
                if (actualMinLength != expectedMinLength) {
                    violations.add(key + ": minLength=" + actualMinLength
                            + ", expected=" + expectedMinLength);
                }
            }
        }

        assertThat(parameterCount).isGreaterThanOrEqualTo(5_000);
        assertThat(violations).isEmpty();
        assertThat(channelRow(
                initSql,
                "rsshub-rsshub-rsshub-transform-html-url-routeparams-1a7a7a494f32"
        ))
                .contains("\"required\":[\"url\"]")
                .contains("\"url\":{\"type\":\"string\",\"minLength\":1,\"title\":\"页面地址\"")
                .contains("\"routeParameterKeys\":[\"title\",\"item\"")
                .doesNotContain("\"routeParameterKeys\":[\"url\"");
    }

    @Test
    void hackerNewsUsesOneResilientDualCapabilityChannelWithoutOverlapReference() throws Exception {
        String initSql = initSql();
        String row = channelRow(initSql, "hacker-news");

        assertThat(row)
                .contains("'custom', true, true, 'executable_channel'")
                .contains("'always', 'json', 'generic_json'")
                .contains("https://hn.algolia.com/api/v1/search?tags=front_page&hitsPerPage=50")
                .doesNotContain("relatedHotlistChannelId")
                .contains("\"itemsPath\":\"hits\"")
                .contains("\"hotPath\":\"points\"");
        assertThat(initSql)
                .contains("\"RSS:hackernews:hnrss.org/frontpage\"")
                .doesNotContain("hacker-news-rss")
                .doesNotContain("relatedHotlistChannelId");
    }

    @Test
    void subscriptionCapabilityIsRestrictedToRssAndNonRssStreamsBecomeHotlists() throws Exception {
        String initSql = initSql();

        assertThat(initSql)
                .contains("订阅渠道只能是 RSS；非 RSS 可执行资讯流统一归入热榜")
                .contains("channel.f_subscription_enabled = true")
                .contains("channel.f_source_kind != 'rss'")
                .contains("f_hotlist_enabled = true")
                .contains("f_subscription_enabled = false")
                .contains("'reason', 'non_rss_executable_channel_is_hotlist'")
                .contains("WITH missing_primary AS")
                .contains("channel.f_platform_id IS NOT NULL");
    }

    @Test
    void xueqiuKeepsOnlyTheDualCapabilityPostFeedAsHotlist() throws Exception {
        String initSql = initSql();

        assertThat(channelRow(initSql, "xueqiu-hot-stock"))
                .contains("'custom', false, false, 'executable_channel'")
                .contains("'manual', 'adapter', 'xueqiu_hotstock'");
        assertThat(channelRow(initSql, "xueqiu-hot-posts"))
                .contains("'https://xueqiu.com/hots/topic/rss'")
                .contains("'always', 'adapter', 'rss_hotlist_adapter'");
        assertThat(referenceChannelRow(initSql, "HOTLIST:xueqiu:hot-posts"))
                .contains("'rss', true, true, 'executable_channel'")
                .contains("'https://xueqiu.com/hots/topic/rss'")
                .contains("'always', 'adapter', 'rss_hotlist_adapter'");
        assertThat(referenceChannelRow(initSql, "HOTLIST:xueqiu:hot-stock"))
                .contains("'custom', false, false, 'executable_channel'")
                .contains("'manual', 'adapter', 'reference_pending'");
        assertThat(initSql)
                .contains("[\"HOTLIST:xueqiu:hot-posts\",\"RSS:xueqiu:/xueqiu/hots\","
                        + "\"RSS:xueqiu:url:xueqiu.com/hots/topic/rss\"]")
                .contains("\"hotlistPolicyVersion\":\"xueqiu-curated-hotlists-v2\"")
                .doesNotContain("'catalog-rss-xueqiu-url-xueqiu-com-hots-topic-rss-");
    }

    @Test
    void xueqiuMarketBoardsReuseTheExistingCookieAwareAdapter() throws Exception {
        String initSql = initSql();

        assertSoftly(softly -> Set.of(
                "HOTLIST:xueqiu:market-sha",
                "HOTLIST:xueqiu:market-shb",
                "HOTLIST:xueqiu:market-sza",
                "HOTLIST:xueqiu:market-szb",
                "HOTLIST:xueqiu:market-cyb",
                "HOTLIST:xueqiu:market-hk",
                "HOTLIST:xueqiu:market-us"
        ).forEach(inventoryKey -> softly.assertThat(referenceChannelRow(initSql, inventoryKey))
                .as(inventoryKey)
                .contains("'adapter', 'xueqiu_hotstock'")
                .contains("'ready'")
                .contains("'active', 'allowed'")
                .contains("\"captureCookies\":true")));
    }

    @Test
    void channelSeedsDoNotOwnDiscoveryOrUserInspirationTypes() throws Exception {
        String initSql = initSql();

        assertThat(initSql)
                .doesNotContain("f_catalog_category_key")
                .doesNotContain("f_inspiration_type");
    }

    @Test
    void initDataSeedsIndustryDictionaryAndAllSevenProfiles() throws Exception {
        String initSql = initSql();

        assertThat(initSql)
                .contains("CREATE TEMP TABLE tmp_inspiration_industry_seed")
                .contains("'ai', 'AI'")
                .contains("'tech', '科技'")
                .contains("'finance', '财经'")
                .contains("'creator', '内容创作'")
                .contains("'cross_border', '跨境电商'")
                .contains("'other', '其他'");

        assertSoftly(softly -> Set.of(
                "heat",
                "dedup",
                "industry",
                "collection",
                "retention",
                "quality",
                "subscription"
        ).forEach(configType -> softly.assertThat(initSql)
                .as(configType)
                .contains("'" + configType + "'")));
        assertThat(initSql)
                .contains("\"channelItemDays\":7")
                .contains("\"collectRecordDays\":7")
                .contains("\"rawObservationDays\":7");
    }

    private String initSql() throws Exception {
        return channelSql()
                + System.lineSeparator()
                + Files.readString(Path.of("sql/inspiration/07_init_data.sql"));
    }

    private String channelSql() throws Exception {
        return Files.readString(Path.of("tools/data/hotspot-channel-reference-compiler.sql"));
    }

    private List<JsonNode> parameterSchemas(String initSql) throws Exception {
        ObjectMapper objectMapper = new ObjectMapper();
        List<JsonNode> schemas = new ArrayList<>();
        for (int index = 0; index < initSql.length(); index++) {
            if (initSql.charAt(index) != '\'') {
                continue;
            }
            StringBuilder literal = new StringBuilder();
            int cursor = index + 1;
            for (; cursor < initSql.length(); cursor++) {
                char current = initSql.charAt(cursor);
                if (current != '\'') {
                    literal.append(current);
                    continue;
                }
                if (cursor + 1 < initSql.length() && initSql.charAt(cursor + 1) == '\'') {
                    literal.append('\'');
                    cursor++;
                    continue;
                }
                break;
            }
            if (cursor >= initSql.length()) {
                break;
            }
            if (initSql.startsWith("::jsonb", cursor + 1)) {
                String json = literal.toString();
                if (json.startsWith("{")) {
                    JsonNode value = objectMapper.readTree(json);
                    if ("object".equals(value.path("type").asText())
                            && value.path("properties").isObject()) {
                        schemas.add(value);
                    }
                }
            }
            index = cursor;
        }
        return schemas;
    }

    private String channelRow(String initSql, String channelKey) {
        return initSql.lines()
                .dropWhile(line -> !line.contains("'" + channelKey + "'"))
                .limit(12)
                .reduce("", (left, right) -> left + "\n" + right);
    }

    private String referenceChannelRow(String initSql, String inventoryKey) {
        return initSql.lines()
                .filter(line -> line.contains("\"" + inventoryKey + "\""))
                .findFirst()
                .orElse("");
    }

    private List<String> referenceChannelDescriptions(String initSql) {
        int valuesStart = initSql.indexOf("INSERT INTO tmp_hotspot_reference_channel_seed VALUES");
        int valuesEnd = initSql.indexOf(
                "-- END GENERATED HOTSPOT REFERENCE CATALOG",
                valuesStart
        );
        assertThat(valuesStart).isGreaterThanOrEqualTo(0);
        assertThat(valuesEnd).isGreaterThan(valuesStart);

        return initSql.substring(valuesStart, valuesEnd).lines()
                .map(String::trim)
                .filter(line -> line.startsWith("("))
                .filter(line -> line.endsWith("),") || line.endsWith(");"))
                .map(this::splitSqlTuple)
                .map(columns -> columns.get(7))
                .map(this::unquoteSqlText)
                .toList();
    }

    private List<String> splitSqlTuple(String row) {
        String normalizedRow = row;
        if (normalizedRow.endsWith(",") || normalizedRow.endsWith(";")) {
            normalizedRow = normalizedRow.substring(0, normalizedRow.length() - 1);
        }
        assertThat(normalizedRow).startsWith("(").endsWith(")");
        String tuple = normalizedRow.substring(1, normalizedRow.length() - 1);
        List<String> columns = new ArrayList<>();
        StringBuilder column = new StringBuilder();
        boolean quoted = false;
        for (int index = 0; index < tuple.length(); index++) {
            char current = tuple.charAt(index);
            if (current == '\'') {
                column.append(current);
                if (quoted && index + 1 < tuple.length() && tuple.charAt(index + 1) == '\'') {
                    column.append('\'');
                    index++;
                    continue;
                }
                quoted = !quoted;
                continue;
            }
            if (current == ',' && !quoted) {
                columns.add(column.toString().trim());
                column.setLength(0);
                continue;
            }
            column.append(current);
        }
        columns.add(column.toString().trim());
        assertThat(columns).hasSize(34);
        return columns;
    }

    private String unquoteSqlText(String value) {
        assertThat(value).startsWith("'").endsWith("'");
        return value.substring(1, value.length() - 1).replace("''", "'");
    }

    private String newsNowBlock(String initSql) {
        int start = initSql.indexOf("-- NewsNow 补充覆盖");
        int end = initSql.indexOf(
                "-- BEGIN GENERATED FOLO RSSHUB ROUTE CATALOG",
                start
        );
        return start < 0 || end <= start ? "" : initSql.substring(start, end);
    }

    private String newsNowChannelSeedRow(String initSql, String channelKey) {
        String block = newsNowBlock(initSql);
        int keyIndex = block.indexOf("'" + channelKey + "'");
        if (keyIndex < 0) {
            return "";
        }
        int start = block.lastIndexOf("    (", keyIndex);
        int end = block.indexOf("\n    ),", keyIndex);
        if (start < 0 || end < 0) {
            return "";
        }
        return block.substring(start, end + 7);
    }
}
