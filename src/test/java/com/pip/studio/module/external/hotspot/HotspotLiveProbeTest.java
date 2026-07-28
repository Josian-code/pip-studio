package com.pip.studio.module.external.hotspot;

import com.pip.studio.common.code.Code;
import com.pip.studio.common.enums.HotspotChannelLifecycleStatusEnum;
import com.pip.studio.common.exception.BusinessException;
import com.pip.studio.module.external.hotspot.model.dto.HotspotFetchChannelDTO;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 热点来源真实网络 probe。默认跳过，只有显式设置 -Dhotspot.liveProbe=true 时才访问外部平台。
 */
class HotspotLiveProbeTest {

    private static final Set<String> JAVA_COLLECT_MODES = Set.of("rss", "json", "html");
    private static final Set<String> BRIDGE_COLLECT_MODES = Set.of();
    private static final Set<String> M1_FIRST_BATCH_SOURCE_KEYS = Set.of(
            "techcrunch",
            "producthunt-today",
            "ithome-news",
            "bbc-world",
            "theverge-rss",
            "ifanr-rss",
            "reddit-technology",
            "linuxdo-hot",
            "openai-news",
            "github-blog",
            "hacker-news",
            "v2ex-share",
            "baidu-hot",
            "zhihu-hot",
            "bilibili-hot-search",
            "weibo-hot",
            "smzdm-hot",
            "sspai-rank",
            "juejin-hot",
            "csdn-hot",
            "cls-telegraph",
            "wallstreetcn-quick",
            "github-trending",
            "github-trending-today",
            "ithome-rankm",
            "caixin-latest",
            "jianshu-hot",
            "36kr-quick",
            "36kr-renqi",
            "fastbull-express",
            "reuters-world",
            "youtube-music-trending",
            "douyin-hot",
            "kuaishou-hot",
            "xiaohongshu-hot",
            "51cto-recommend",
            "ngabbs-hot"
    );

    @Test
    void liveProbeLowRiskSourcesWhenExplicitlyEnabled() {
        Assumptions.assumeTrue(Boolean.getBoolean("hotspot.liveProbe"), "set -Dhotspot.liveProbe=true to run live hotspot probe");

        HotspotFetchClient fetchService = new HotspotFetchClient();
        List<ProbeResult> results = new ArrayList<>();
        for (ProbeSource source : firstBatchSources()) {
            results.add(probe(fetchService, source));
        }

        printResults(results);
        Assumptions.assumeFalse(
                environmentBlocksAllJavaFetches(results),
                "current JVM environment blocks hotspot live probe network access; rerun in a non-restricted environment"
        );

        assertThat(results)
                .filteredOn(result -> "enabled".equals(result.pool()) && "rss".equals(result.collectMode()))
                .isNotEmpty();
        assertThat(results)
                .filteredOn(result -> "enabled".equals(result.pool()) && "json".equals(result.collectMode()))
                .isNotEmpty();
        assertThat(results)
                .filteredOn(result -> "enabled".equals(result.pool()) && "html".equals(result.collectMode()))
                .isNotEmpty();
        assertThat(results)
                .filteredOn(result -> "enabled".equals(result.pool()) && "domestic".equals(result.region()))
                .isNotEmpty();
        assertThat(results)
                .filteredOn(result -> "enabled".equals(result.pool()) && !"domestic".equals(result.region()))
                .isNotEmpty();
    }

    @Test
    void liveProbeReferenceBackedSolvedChannelsWhenExplicitlyEnabled() {
        Assumptions.assumeTrue(Boolean.getBoolean("hotspot.liveProbe"), "set -Dhotspot.liveProbe=true to run live hotspot probe");

        HotspotFetchClient fetchService = new HotspotFetchClient();
        List<ProbeResult> results = List.of(
                source(
                        "coolapk-hot",
                        "coolapk",
                        "domestic",
                        "酷安今日最热",
                        "json",
                        "active",
                        false,
                        "https://www.coolapk.com/",
                        "{\"apiUrl\":\"https://api.coolapk.com/v6/page/dataList?url=%2Ffeed%2FstatList%3FcacheExpires%3D300%26statType%3Dday%26sortField%3Ddetailnum%26title%3D%E4%BB%8A%E6%97%A5%E7%83%AD%E9%97%A8&title=%E4%BB%8A%E6%97%A5%E7%83%AD%E9%97%A8&subTitle=&page=1\",\"sourceName\":\"酷安今日最热\",\"referer\":\"https://www.coolapk.com/\",\"signatureStrategy\":\"coolapk_app_token\",\"itemsPath\":\"data\",\"externalIdPath\":\"id\",\"titlePath\":\"title|message\",\"urlTemplate\":\"https://www.coolapk.com{url}\",\"summaryPath\":\"message|ttitle|title\",\"imagePath\":\"tpic|pic\",\"authorPath\":\"username\",\"hotPath\":\"likenum|replynum\",\"rawHeatTextPath\":\"likenum|replynum\",\"metricPaths\":{\"likes\":\"likenum\",\"comments\":\"replynum\",\"favorites\":\"favnum\",\"views\":\"hitnum\"},\"publishedAtPath\":\"dateline\",\"headers\":{\"Referer\":\"https://www.coolapk.com/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"
                ),
                source(
                        "youtube-music-trending",
                        "youtube",
                        "international",
                        "YouTube Music Trending US",
                        "json",
                        "active",
                        false,
                        "https://charts.youtube.com/charts/TrendingVideos/us",
                        "{\"apiUrl\":\"https://charts.youtube.com/youtubei/v1/browse?alt=json&key=AIzaSyCzEW7JUJdSql0-2V4tHUb6laYm4iAE_dM\",\"sourceName\":\"YouTube Music Trending US\",\"method\":\"POST\",\"contentType\":\"application/json; charset=utf-8\",\"body\":{\"browseId\":\"FEmusic_analytics_charts_home\",\"context\":{\"capabilities\":{},\"client\":{\"clientName\":\"WEB_MUSIC_ANALYTICS\",\"clientVersion\":\"0.2\",\"experimentIds\":[],\"experimentsToken\":\"\",\"gl\":\"US\",\"hl\":\"en\",\"theme\":\"MUSIC\"},\"request\":{\"internalExperimentFlags\":[]}},\"query\":\"chart_params_type=WEEK&perspective=CHART&flags=viral_video_chart&selected_chart=TRACKS&chart_params_id=weekly:0:0:us\"},\"itemsPath\":\"contents.sectionListRenderer.contents[0].musicAnalyticsSectionRenderer.content.videos[1].videoViews\",\"externalIdPath\":\"id\",\"rankPath\":\"chartEntryMetadata.currentPosition\",\"titlePath\":\"title|name\",\"urlTemplate\":\"https://www.youtube.com/watch?v={id}\",\"summaryPath\":\"channelName|title\",\"imagePath\":\"thumbnail.thumbnails[4].url|thumbnail.thumbnails[2].url|thumbnail.thumbnails[0].url\",\"authorPath\":\"artists[0].name|channelName\",\"rawHeatTextPath\":\"chartEntryMetadata.currentPosition\",\"metricPaths\":{\"position\":\"chartEntryMetadata.currentPosition\",\"durationSeconds\":\"videoDuration\"},\"headers\":{\"Accept\":\"application/json\",\"Referer\":\"https://charts.youtube.com/\",\"User-Agent\":\"Mozilla/5.0\"}}"
                )
        ).stream().map(source -> probe(fetchService, source)).toList();

        printResults(results);
        assertThat(results)
                .allSatisfy(result -> {
                    assertThat(result.pool()).isEqualTo("enabled");
                    assertThat(result.itemCount()).isGreaterThan(0);
                });
    }

    @Test
    void firstBatchSourcesCoverM1PlanSourceList() {
        assertThat(firstBatchSources())
                .extracting(ProbeSource::sourceKey)
                .containsExactlyInAnyOrderElementsOf(M1_FIRST_BATCH_SOURCE_KEYS);
    }

    @Test
    void restrictedTrialSourcesStayDeferredWithRiskEvidence() {
        HotspotFetchClient fetchService = new HotspotFetchClient();

        assertThat(firstBatchSources())
                .filteredOn(source -> Set.of(
                        "douyin-hot",
                        "kuaishou-hot",
                        "xiaohongshu-hot",
                        "51cto-recommend",
                        "ngabbs-hot"
                ).contains(source.sourceKey()))
                .extracting(source -> probe(fetchService, source))
                .allSatisfy(result -> {
                    assertThat(result.pool()).isEqualTo("deferred");
                    assertThat(result.dependencyNeeded()).isTrue();
                    assertThat(result.blockedStage()).isNotBlank();
                    assertThat(result.nextAction()).isNotBlank();
                    assertThat(result.riskLevel()).isIn("medium", "high");
                });
    }

    @Test
    void detectsSandboxNetworkBlockWhenAllJavaSourcesAreDenied() {
        List<ProbeResult> results = List.of(
                denied("techcrunch", "techcrunch", "international", "rss"),
                denied("hacker-news", "hackernews", "international", "json"),
                denied("github-trending", "github", "global", "html"),
                new ProbeResult(
                        "reuters-world",
                        "reuters",
                        "international",
                        "rss",
                        "deferred",
                        0,
                        0,
                        "discover_url",
                        "deferred",
                        "缺少自部署 bridge 实例或 bridge base URL",
                        true,
                        "配置 RSSHub / rss-bridge 实例后重新 probe",
                        "medium"
                )
        );

        assertThat(environmentBlocksAllJavaFetches(results)).isTrue();
    }

    @Test
    void detectsSandboxNetworkBlockWhenAllJavaSourcesReturnGenericConnectException() {
        List<ProbeResult> results = List.of(
                deniedWithMessage("techcrunch", "techcrunch", "international", "rss", "热点来源请求失败 cause=ConnectException:ConnectException"),
                deniedWithMessage("hacker-news", "hackernews", "international", "json", "热点来源请求失败 cause=ConnectException:ConnectException"),
                deniedWithMessage("github-trending", "github", "global", "html", "热点来源请求失败 cause=ConnectException:ConnectException"),
                new ProbeResult(
                        "reuters-world",
                        "reuters",
                        "international",
                        "rss",
                        "deferred",
                        0,
                        0,
                        "discover_url",
                        "deferred",
                        "缺少自部署 bridge 实例或 bridge base URL",
                        true,
                        "配置 RSSHub / rss-bridge 实例后重新 probe",
                        "medium"
                )
        );

        assertThat(environmentBlocksAllJavaFetches(results)).isTrue();
    }

    @Test
    void detectsSandboxNetworkBlockWhenNonAttemptedJavaSourcesAreDeferred() {
        List<ProbeResult> results = List.of(
                deniedWithMessage("techcrunch", "techcrunch", "international", "rss", "热点来源请求失败 cause=ConnectException:ConnectException"),
                deniedWithMessage("hacker-news", "hackernews", "international", "json", "热点来源请求失败 cause=ConnectException:ConnectException"),
                deniedWithMessage("github-trending", "github", "global", "html", "热点来源请求失败 cause=ConnectException:ConnectException"),
                new ProbeResult(
                        "51cto-recommend",
                        "51cto",
                        "domestic",
                        "json",
                        "deferred",
                        0,
                        0,
                        "auth",
                        "deferred",
                        "来源需要登录态或授权配置",
                        true,
                        "记录风险并进入下一轮专项",
                        "high"
                ),
                new ProbeResult(
                        "ngabbs-hot",
                        "ngabbs",
                        "domestic",
                        "json",
                        "deferred",
                        0,
                        0,
                        "stability",
                        "deferred",
                        "来源仍在候选状态，需要验证后启用",
                        true,
                        "记录风险并进入下一轮专项",
                        "medium"
                )
        );

        assertThat(environmentBlocksAllJavaFetches(results)).isTrue();
    }

    private ProbeResult denied(String sourceKey, String platformKey, String region, String collectMode) {
        return deniedWithMessage(
                sourceKey,
                platformKey,
                region,
                collectMode,
                "热点来源请求失败 cause=ConnectException:Operation not permitted"
        );
    }

    private ProbeResult deniedWithMessage(String sourceKey, String platformKey, String region, String collectMode, String message) {
        return new ProbeResult(
                sourceKey,
                platformKey,
                region,
                collectMode,
                "degraded",
                0,
                1,
                "fetch",
                String.valueOf(Code.HOTSPOT_SOURCE_REQUEST_FAILED.getCode()),
                message,
                false,
                "低频重试；若持续 403/429/验证码则转 deferred",
                "low"
        );
    }

    private ProbeResult probe(HotspotFetchClient fetchService, ProbeSource source) {
        long started = System.currentTimeMillis();
        if (!isCollectable(source)) {
            return new ProbeResult(
                    source.sourceKey(),
                    source.platformKey(),
                    source.region(),
                    source.collectMode(),
                    "deferred",
                    0,
                    System.currentTimeMillis() - started,
                    blockedStage(source),
                    "deferred",
                    collectBlockReason(source),
                    true,
                    nextAction(source),
                    riskLevel(source)
            );
        }
        try {
            List<HotspotFetchedItem> items = fetch(fetchService, channel(source), 5).items();
            int itemCount = items == null ? 0 : items.size();
            if (itemCount <= 0) {
                return new ProbeResult(
                        source.sourceKey(),
                        source.platformKey(),
                        source.region(),
                        source.collectMode(),
                        "degraded",
                        0,
                        System.currentTimeMillis() - started,
                        "parse",
                        String.valueOf(Code.HOTSPOT_SOURCE_EMPTY_RESULT.getCode()),
                        Code.HOTSPOT_SOURCE_EMPTY_RESULT.getMessage(),
                        false,
                        "检查公开配置和解析字段后重新 probe",
                        riskLevel(source)
                );
            }
            return new ProbeResult(
                    source.sourceKey(),
                    source.platformKey(),
                    source.region(),
                    source.collectMode(),
                    "enabled",
                    itemCount,
                    System.currentTimeMillis() - started,
                    "",
                    "",
                    "",
                    false,
                    "进入 P3.3-E 单来源刷新闭环验收",
                    "low"
            );
        } catch (BusinessException ex) {
            return failed(source, started, String.valueOf(ex.getCodeInt()), errorMessage(ex));
        } catch (Exception ex) {
            return failed(source, started, String.valueOf(Code.HOTSPOT_REFRESH_FAILED.getCode()), errorMessage(ex));
        }
    }

    private String errorMessage(Exception ex) {
        if (ex == null) {
            return "";
        }
        String message = ex.getMessage() == null ? "" : ex.getMessage();
        Throwable cause = ex.getCause();
        if (cause == null) {
            return message;
        }
        String causeMessage = cause.getMessage() == null ? cause.getClass().getSimpleName() : cause.getMessage();
        return message + " cause=" + cause.getClass().getSimpleName() + ":" + causeMessage;
    }

    private ProbeResult failed(ProbeSource source, long started, String errorCode, String errorMessage) {
        return new ProbeResult(
                source.sourceKey(),
                source.platformKey(),
                source.region(),
                source.collectMode(),
                "degraded",
                0,
                System.currentTimeMillis() - started,
                "fetch",
                errorCode,
                errorMessage == null ? "" : errorMessage,
                false,
                "低频重试；若持续 403/429/验证码则转 deferred",
                riskLevel(source)
        );
    }

    private boolean isCollectable(ProbeSource source) {
        if (source.authRequired()) {
            return false;
        }
        if (!HotspotChannelLifecycleStatusEnum.isBackendCollectableValue(source.status())) {
            return false;
        }
        if (BRIDGE_COLLECT_MODES.contains(source.collectMode())) {
            return false;
        }
        return JAVA_COLLECT_MODES.contains(source.collectMode()) && !source.rawConfigJson().isBlank();
    }

    private String blockedStage(ProbeSource source) {
        if (source.authRequired() || "requires_auth".equals(source.status())) {
            return "auth";
        }
        if (BRIDGE_COLLECT_MODES.contains(source.collectMode()) || source.rawConfigJson().isBlank()) {
            return "discover_url";
        }
        if ("adapter".equals(source.collectMode()) || "restricted".equals(source.status())) {
            return "stability";
        }
        return "stability";
    }

    private String collectBlockReason(ProbeSource source) {
        if ("adapter".equals(source.collectMode())) {
            return "受限 adapter 渠道，本版本只记录卡点";
        }
        if (BRIDGE_COLLECT_MODES.contains(source.collectMode())) {
            return "缺少自部署 bridge 实例或 bridge base URL";
        }
        if (source.rawConfigJson().isBlank()) {
            return "缺少公开采集配置";
        }
        if ("candidate".equals(source.status())) {
            return "来源仍在候选状态，需要验证后启用";
        }
        if (source.authRequired()) {
            return "来源需要登录态或授权配置";
        }
        return "当前来源不能进入普通 Java 采集";
    }

    private String nextAction(ProbeSource source) {
        if (BRIDGE_COLLECT_MODES.contains(source.collectMode())) {
            return "配置 RSSHub / rss-bridge 实例后重新 probe";
        }
        if ("adapter".equals(source.collectMode())) {
            return "进入受限 adapter 专项，不阻塞 M1";
        }
        if (source.rawConfigJson().isBlank()) {
            return "补齐 feedUrl / apiUrl / pageUrl 后重新 probe";
        }
        return "记录风险并进入下一轮专项";
    }

    private String riskLevel(ProbeSource source) {
        if (source.authRequired() || "adapter".equals(source.collectMode()) || "restricted".equals(source.status())) {
            return "high";
        }
        if (BRIDGE_COLLECT_MODES.contains(source.collectMode())) {
            return "medium";
        }
        if ("candidate".equals(source.status())) {
            return "medium";
        }
        return "low";
    }

    private boolean environmentBlocksAllJavaFetches(List<ProbeResult> results) {
        List<ProbeResult> javaResults = results.stream()
                .filter(result -> JAVA_COLLECT_MODES.contains(result.collectMode()))
                .filter(result -> !"deferred".equals(result.pool()))
                .toList();
        return !javaResults.isEmpty() && javaResults.stream().allMatch(this::environmentBlockedJavaFetch);
    }

    private boolean environmentBlockedJavaFetch(ProbeResult result) {
        String message = oneLine(result.message());
        return "fetch".equals(result.blockedStage())
                && !"enabled".equals(result.pool())
                && (message.contains("Operation not permitted")
                || message.contains("ConnectException:ConnectException"));
    }

    private HotspotFetchChannelDTO channel(ProbeSource source) {
        return new HotspotFetchChannelDTO(
                source.sourceKey(),
                source.sourceName(),
                source.collectMode(),
                source.homeUrl(),
                source.rawConfigJson()
        );
    }

    private HotspotFetchResult fetch(
            HotspotFetchClient client,
            HotspotFetchChannelDTO channel,
            int limit
    ) {
        return switch (channel.collectMode()) {
            case "json" -> client.fetchJsonApi(channel, limit);
            case "html" -> client.fetchHtml(channel, limit);
            default -> client.fetchFeed(channel, limit);
        };
    }

    private List<ProbeSource> firstBatchSources() {
        return List.of(
                source("techcrunch", "techcrunch", "international", "TechCrunch", "rss", "enabled", false, "https://techcrunch.com/", "{\"feedUrl\":\"https://techcrunch.com/feed/\",\"sourceName\":\"TechCrunch\"}"),
                source("producthunt-today", "producthunt", "international", "Product Hunt", "rss", "enabled", false, "https://www.producthunt.com/", "{\"feedUrl\":\"https://www.producthunt.com/feed\",\"sourceName\":\"Product Hunt\"}"),
                source("ithome-news", "ithome", "domestic", "IT之家", "rss", "enabled", false, "https://www.ithome.com/", "{\"feedUrl\":\"https://www.ithome.com/rss/\",\"sourceName\":\"IT之家\"}"),
                source("bbc-world", "bbc", "international", "BBC World", "rss", "enabled", false, "https://www.bbc.com/news", "{\"feedUrl\":\"https://feeds.bbci.co.uk/news/world/rss.xml\",\"sourceName\":\"BBC World\"}"),
                source("theverge-rss", "theverge", "international", "The Verge", "rss", "enabled", false, "https://www.theverge.com/", "{\"feedUrl\":\"https://www.theverge.com/rss/index.xml\",\"sourceName\":\"The Verge\"}"),
                source("ifanr-rss", "ifanr", "domestic", "爱范儿", "rss", "enabled", false, "https://www.ifanr.com/", "{\"feedUrl\":\"https://www.ifanr.com/feed\",\"sourceName\":\"爱范儿\"}"),
                source("reddit-technology", "reddit", "international", "Reddit Technology", "rss", "enabled", false, "https://www.reddit.com/r/technology/", "{\"feedUrl\":\"https://www.reddit.com/r/technology/.rss\",\"sourceName\":\"Reddit Technology\",\"headers\":{\"User-Agent\":\"PipStudioHotspotBot/1.0\"}}"),
                source("linuxdo-hot", "linuxdo", "domestic", "Linux.do", "rss", "enabled", false, "https://linux.do/", "{\"feedUrl\":\"https://linux.do/top.rss?period=weekly\",\"sourceName\":\"Linux.do\"}"),
                source("openai-news", "openai", "international", "OpenAI News", "rss", "enabled", false, "https://openai.com/news/", "{\"feedUrl\":\"https://openai.com/news/rss.xml\",\"sourceName\":\"OpenAI News\"}"),
                source("github-blog", "github", "international", "GitHub Blog", "rss", "enabled", false, "https://github.blog/", "{\"feedUrl\":\"https://github.blog/feed/\",\"sourceName\":\"GitHub Blog\"}"),
                source("hacker-news", "hackernews", "international", "Hacker News", "json", "enabled", false, "https://news.ycombinator.com/", "{\"apiUrl\":\"https://hn.algolia.com/api/v1/search?tags=front_page&hitsPerPage=50\",\"sourceName\":\"Hacker News\",\"itemsPath\":\"hits\",\"externalIdPath\":\"objectID|story_id\",\"titlePath\":\"title|story_title\",\"urlPath\":\"url\",\"urlTemplate\":\"https://news.ycombinator.com/item?id={objectID}\",\"summaryPath\":\"story_text|comment_text|title\",\"hotPath\":\"points\",\"rawHeatTextPath\":\"points\",\"metricPaths\":{\"points\":\"points\",\"comments\":\"num_comments\"},\"authorPath\":\"author\",\"publishedAtPath\":\"created_at\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Accept-Language\":\"en-US,en;q=0.9\"}}"),
                source("v2ex-share", "v2ex", "domestic", "V2EX 分享", "json", "enabled", false, "https://v2ex.com/", "{\"apiUrl\":\"https://www.v2ex.com/feed/share.json\",\"sourceName\":\"V2EX 分享\",\"itemsPath\":\"items\",\"externalIdPath\":\"id|url\",\"titlePath\":\"title\",\"urlPath\":\"url\",\"summaryPath\":\"stripHtml:content_html|summary|title\",\"authorPath\":\"author.name|authors[0].name\",\"publishedAtPath\":\"date_modified|date_published\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("sspai-rank", "sspai", "domestic", "少数派", "json", "enabled", false, "https://sspai.com/", "{\"apiUrl\":\"https://sspai.com/api/v1/article/tag/page/get?limit=40&tag=%E7%83%AD%E9%97%A8%E6%96%87%E7%AB%A0\",\"sourceName\":\"少数派\",\"referer\":\"https://sspai.com/\",\"itemsPath\":\"data\",\"externalIdPath\":\"id\",\"titlePath\":\"title\",\"urlTemplate\":\"https://sspai.com/post/{id}\",\"summaryPath\":\"summary\",\"imageUrlTemplate\":\"https://cdnfile.sspai.com/{banner}\",\"authorPath\":\"author.nickname\",\"hotPath\":\"like_count|comment_count\",\"rawHeatTextPath\":\"like_count\",\"metricPaths\":{\"likes\":\"like_count\",\"comments\":\"comment_count\"},\"publishedAtPath\":\"released_time\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://sspai.com/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("baidu-hot", "baidu", "domestic", "百度热搜", "json", "enabled", false, "https://top.baidu.com/", "{\"apiUrl\":\"https://top.baidu.com/api/board?platform=wise&tab=realtime\",\"sourceName\":\"百度热搜\",\"itemsPath\":\"data.cards[0].content[0].content\",\"titlePath\":\"word\",\"urlPath\":\"url\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://top.baidu.com/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("zhihu-hot", "zhihu", "domestic", "知乎热榜", "json", "enabled", false, "https://www.zhihu.com/hot", "{\"apiUrl\":\"https://api.zhihu.com/topstory/hot-lists/total?limit=50\",\"sourceName\":\"知乎热榜\",\"referer\":\"https://www.zhihu.com/hot\",\"itemsPath\":\"data\",\"externalIdPath\":\"target.id\",\"titlePath\":\"target.title\",\"urlTemplate\":\"https://www.zhihu.com/question/{target.id}\",\"summaryPath\":\"target.excerpt\",\"imagePath\":\"children[0].thumbnail\",\"authorPath\":\"target.author.name\",\"hotPath\":\"detail_text\",\"rawHeatTextPath\":\"detail_text\",\"publishedAtPath\":\"target.created\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://www.zhihu.com/hot\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("bilibili-hot-search", "bilibili", "domestic", "哔哩哔哩热搜", "json", "enabled", false, "https://www.bilibili.com/", "{\"apiUrl\":\"https://s.search.bilibili.com/main/hotword?limit=30\",\"sourceName\":\"哔哩哔哩热搜\",\"referer\":\"https://www.bilibili.com/\",\"itemsPath\":\"list\",\"externalIdPath\":\"keyword|hot_id\",\"rankPath\":\"pos|id\",\"titlePath\":\"show_name|keyword\",\"urlTemplate\":\"https://search.bilibili.com/all?keyword={urlEncode:keyword}\",\"summaryPath\":\"keyword|show_name\",\"imagePath\":\"icon\",\"hotPath\":\"heat_score|score|pos\",\"rawHeatTextPath\":\"heat_score|score|heat_layer\",\"metricPaths\":{\"heatScore\":\"heat_score\",\"score\":\"score\",\"position\":\"pos\",\"wordType\":\"word_type\"},\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://www.bilibili.com/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("weibo-hot", "weibo", "domestic", "微博实时热搜", "json", "enabled", false, "https://weibo.com/", "{\"apiUrl\":\"https://weibo.com/ajax/side/hotSearch\",\"sourceName\":\"微博实时热搜\",\"referer\":\"https://weibo.com/\",\"itemsPath\":\"data.realtime\",\"externalIdPath\":\"mid|word_scheme|word\",\"titlePath\":\"word|word_scheme|note\",\"urlTemplate\":\"https://s.weibo.com/weibo?q={urlEncode:word}\",\"summaryPath\":\"note|word_scheme\",\"hotPath\":\"num|realpos|rank\",\"rankPath\":\"realpos|rank\",\"rawHeatTextPath\":\"num|realpos|rank\",\"metricPaths\":{\"heat\":\"num\",\"rank\":\"rank\",\"realpos\":\"realpos\"},\"publishedAtPath\":\"onboard_time\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://weibo.com/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("smzdm-hot", "smzdm", "domestic", "什么值得买今日热门", "json", "enabled", false, "https://www.smzdm.com/top/", "{\"apiUrl\":\"https://post.smzdm.com/rank/json_more/?unit=1\",\"sourceName\":\"什么值得买今日热门\",\"referer\":\"https://www.smzdm.com/top/\",\"itemsPath\":\"data\",\"externalIdPath\":\"article_id\",\"titlePath\":\"title\",\"urlPath\":\"jump_link\",\"summaryPath\":\"content\",\"imagePath\":\"pic_url\",\"authorPath\":\"nickname\",\"hotPath\":\"collection_count\",\"rawHeatTextPath\":\"collection_count\",\"metricPaths\":{\"collections\":\"collection_count\"},\"publishedAtPath\":\"time_sort\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://www.smzdm.com/top/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("juejin-hot", "juejin", "domestic", "稀土掘金", "json", "enabled", false, "https://juejin.cn/", "{\"apiUrl\":\"https://api.juejin.cn/content_api/v1/content/article_rank?category_id=1&type=hot&spider=0\",\"sourceName\":\"稀土掘金\",\"itemsPath\":\"data\",\"externalIdPath\":\"content.content_id\",\"titlePath\":\"content.title\",\"urlTemplate\":\"https://juejin.cn/post/{content.content_id}\",\"summaryPath\":\"author.name\",\"authorPath\":\"author.name\",\"hotPath\":\"content_counter.hot_rank\",\"rawHeatTextPath\":\"content_counter.hot_rank\",\"metricPaths\":{\"views\":\"content_counter.view\",\"likes\":\"content_counter.digg\",\"comments\":\"content_counter.comment_count\",\"collects\":\"content_counter.collect\",\"hotRank\":\"content_counter.hot_rank\"}}"),
                source("csdn-hot", "csdn", "domestic", "CSDN", "json", "enabled", false, "https://www.csdn.net/", "{\"apiUrl\":\"https://blog.csdn.net/phoenix/web/blog/hot-rank?page=0&pageSize=30\",\"sourceName\":\"CSDN\",\"itemsPath\":\"data\",\"externalIdPath\":\"articleId|articleIdStr|articleDetailUrl\",\"titlePath\":\"articleTitle\",\"urlPath\":\"articleDetailUrl\",\"summaryPath\":\"nickName\",\"imagePath\":\"picList[0]\",\"authorPath\":\"nickName\",\"hotPath\":\"hotRankScore\",\"rawHeatTextPath\":\"hotRankScore\",\"metricPaths\":{\"hotRankScore\":\"hotRankScore\",\"readCount\":\"readCount\",\"commentCount\":\"commentCount\"},\"publishedAtPath\":\"period\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://www.csdn.net/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("cls-telegraph", "cls", "domestic", "财联社电报", "json", "enabled", false, "https://www.cls.cn/", "{\"apiUrl\":\"https://www.cls.cn/v1/roll/get_roll_list\",\"sourceName\":\"财联社电报\",\"referer\":\"https://www.cls.cn/telegraph\",\"signatureType\":\"cls\",\"queryParams\":{\"refresh_type\":\"1\",\"rn\":\"30\",\"last_time\":\"{nowSeconds}\"},\"itemsPath\":\"data.roll_data\",\"externalIdPath\":\"id\",\"titlePath\":\"title|brief\",\"urlTemplate\":\"https://www.cls.cn/detail/{id}\",\"summaryPath\":\"brief\",\"hotPath\":\"id\",\"rawHeatTextPath\":\"id\",\"metricPaths\":{\"id\":\"id\"},\"publishedAtPath\":\"ctime\",\"excludeRules\":[{\"path\":\"is_ad\",\"equals\":\"1\"}],\"headers\":{\"Referer\":\"https://www.cls.cn/telegraph\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("wallstreetcn-quick", "wallstreetcn", "domestic", "华尔街见闻快讯", "json", "enabled", false, "https://wallstreetcn.com/", "{\"apiUrl\":\"https://api-one.wallstcn.com/apiv1/content/lives?channel=global-channel&limit=30\",\"sourceName\":\"华尔街见闻快讯\",\"itemsPath\":\"data.items\",\"externalIdPath\":\"id|resource.id\",\"titlePath\":\"title|content_text\",\"urlPath\":\"uri\",\"summaryPath\":\"content_text\",\"authorPath\":\"author.display_name|resource.author.display_name\",\"hotPath\":\"score\",\"rawHeatTextPath\":\"score\",\"metricPaths\":{\"score\":\"score\"},\"publishedAtPath\":\"display_time\",\"headers\":{\"Referer\":\"https://wallstreetcn.com/live/global\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("github-trending", "github", "global", "GitHub Trending", "html", "enabled", false, "https://github.com/trending?since=daily", "{\"pageUrl\":\"https://github.com/trending?since=daily\",\"sourceName\":\"GitHub Trending\",\"referer\":\"https://github.com/\",\"itemSelector\":\"article.Box-row\",\"externalIdSelector\":\"h2 a[href]\",\"externalIdAttribute\":\"href\",\"titleSelector\":\"h2 a[href]\",\"urlSelector\":\"h2 a[href]\",\"urlAttribute\":\"href\",\"summarySelector\":\"p\",\"hotSelector\":\"span.float-sm-right\",\"rawHeatTextSelector\":\"span.float-sm-right\",\"metricSelectors\":{\"starsToday\":\"span.float-sm-right\",\"totalStars\":\"a[href$='/stargazers']\",\"forks\":\"a[href$='/forks']\",\"language\":\"[itemprop=programmingLanguage]\"},\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://github.com/\",\"Accept-Language\":\"en-US,en;q=0.9,zh-CN;q=0.8\"}}"),
                source("github-trending-today", "github", "global", "GitHub Trending Today", "html", "enabled", false, "https://github.com/trending?spoken_language_code=", "{\"pageUrl\":\"https://github.com/trending?spoken_language_code=\",\"sourceName\":\"GitHub Trending Today\",\"referer\":\"https://github.com/\",\"itemSelector\":\"article.Box-row\",\"externalIdSelector\":\"h2 a[href]\",\"externalIdAttribute\":\"href\",\"titleSelector\":\"h2 a[href]\",\"urlSelector\":\"h2 a[href]\",\"urlAttribute\":\"href\",\"summarySelector\":\"p\",\"hotSelector\":\"span.float-sm-right\",\"rawHeatTextSelector\":\"span.float-sm-right\",\"metricSelectors\":{\"starsToday\":\"span.float-sm-right\",\"totalStars\":\"a[href$='/stargazers']\",\"forks\":\"a[href$='/forks']\",\"language\":\"[itemprop=programmingLanguage]\"},\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://github.com/\",\"Accept-Language\":\"en-US,en;q=0.9,zh-CN;q=0.8\"}}"),
                source("ithome-rankm", "ithome", "domestic", "IT之家热榜", "html", "enabled", false, "https://m.ithome.com/rankm/", "{\"pageUrl\":\"https://m.ithome.com/rankm/\",\"sourceName\":\"IT之家热榜\",\"referer\":\"https://m.ithome.com/rankm/\",\"itemSelector\":\".rank-box .placeholder\",\"externalIdSelector\":\"a\",\"externalIdAttribute\":\"href\",\"titleSelector\":\".plc-title\",\"urlSelector\":\"a\",\"urlAttribute\":\"href\",\"summarySelector\":\".plc-title\",\"imageSelector\":\"img\",\"imageAttribute\":\"data-original\",\"hotSelector\":\".review-num\",\"rawHeatTextSelector\":\".review-num\",\"metricSelectors\":{\"commentCount\":\".review-num\"},\"publishedAtSelector\":\"span.post-time\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://m.ithome.com/rankm/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("caixin-latest", "caixin", "domestic", "财新网", "html", "enabled", false, "https://www.caixin.com/", "{\"pageUrl\":\"https://www.caixin.com/\",\"sourceName\":\"财新网\",\"itemSelector\":\".news_list dl\",\"titleSelector\":\"dd p a\",\"urlSelector\":\"dd p a\",\"urlAttribute\":\"href\",\"summarySelector\":\"dd span\",\"imageSelector\":\"dt img\",\"imageAttribute\":\"src\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://www.caixin.com/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("jianshu-hot", "jianshu", "domestic", "简书热门推荐", "html", "enabled", false, "https://www.jianshu.com/", "{\"pageUrl\":\"https://www.jianshu.com/\",\"sourceName\":\"简书热门推荐\",\"itemSelector\":\"ul.note-list li\",\"externalIdSelector\":\"a.title\",\"externalIdAttribute\":\"href\",\"titleSelector\":\"a.title\",\"urlSelector\":\"a.title\",\"urlAttribute\":\"href\",\"summarySelector\":\"p.abstract\",\"imageSelector\":\"img\",\"authorSelector\":\"a.nickname\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://www.jianshu.com/\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("36kr-quick", "36kr", "domestic", "36氪快讯", "html", "enabled", false, "https://www.36kr.com/newsflashes", "{\"pageUrl\":\"https://www.36kr.com/newsflashes\",\"sourceName\":\"36氪快讯\",\"referer\":\"https://www.36kr.com/newsflashes\",\"itemSelector\":\".newsflash-item\",\"externalIdSelector\":\"a.item-title\",\"externalIdAttribute\":\"href\",\"titleSelector\":\"a.item-title\",\"urlSelector\":\"a.item-title\",\"urlAttribute\":\"href\",\"summarySelector\":\"a.item-title\",\"publishedAtSelector\":\".time\",\"rawHeatTextSelector\":\".time\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://www.36kr.com/newsflashes\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("36kr-renqi", "36kr", "domestic", "36氪人气榜", "json", "enabled", false, "https://m.36kr.com/hot-list-m", "{\"apiUrl\":\"https://gateway.36kr.com/api/mis/nav/home/nav/rank/hot\",\"sourceName\":\"36氪人气榜\",\"method\":\"POST\",\"contentType\":\"application/json; charset=utf-8\",\"body\":{\"partner_id\":\"wap\",\"param\":{\"siteId\":1,\"platformId\":2},\"timestamp\":\"{nowMillis}\"},\"itemsPath\":\"data.hotRankList\",\"externalIdPath\":\"itemId\",\"titlePath\":\"templateMaterial.widgetTitle|title\",\"urlTemplate\":\"https://www.36kr.com/p/{itemId}\",\"summaryPath\":\"templateMaterial.summary|summary\",\"imagePath\":\"templateMaterial.widgetImage\",\"authorPath\":\"templateMaterial.authorName|authorName\",\"hotPath\":\"templateMaterial.statRead|templateMaterial.statCollect|statRead\",\"rawHeatTextPath\":\"templateMaterial.statRead|templateMaterial.statCollect|statRead\",\"metricPaths\":{\"reads\":\"templateMaterial.statRead\",\"collects\":\"templateMaterial.statCollect\",\"comments\":\"templateMaterial.statComment\",\"likes\":\"templateMaterial.statPraise\"},\"publishedAtPath\":\"publishTime\",\"headers\":{\"Origin\":\"https://m.36kr.com\",\"Referer\":\"https://m.36kr.com/hot-list-m\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("fastbull-express", "fastbull", "international", "FastBull快讯", "html", "enabled", false, "https://www.fastbull.com/", "{\"pageUrl\":\"https://www.fastbull.com/cn/express-news\",\"sourceName\":\"FastBull快讯\",\"referer\":\"https://www.fastbull.com/cn/express-news\",\"itemSelector\":\".content-list.news-list\",\"externalIdSelector\":\"\",\"externalIdAttribute\":\"data-id\",\"titleSelector\":\".title_name\",\"urlSelector\":\".shear_box[data-href]\",\"urlAttribute\":\"data-href\",\"summarySelector\":\".title_name\",\"publishedAtSelector\":\"\",\"publishedAtAttribute\":\"data-date\",\"rawHeatTextSelector\":\"\",\"rawHeatTextAttribute\":\"data-date\",\"headers\":{\"User-Agent\":\"Mozilla/5.0\",\"Referer\":\"https://www.fastbull.com/cn/express-news\",\"Accept-Language\":\"zh-CN,zh;q=0.9\"}}"),
                source("reuters-world", "reuters", "international", "Reuters World", "rss", "candidate", false, "https://www.reuters.com/", "{\"dependencyNeeded\":\"bridge_instance\",\"blockedStage\":\"discover_url\",\"nextAction\":\"配置 rss-bridge 实例 baseUrl 后再启用\",\"sampleRoute\":\"ReutersBridge\"}"),
                source("youtube-music-trending", "youtube", "international", "YouTube Music Trending US", "json", "active", false, "https://charts.youtube.com/charts/TrendingVideos/us", "{\"apiUrl\":\"https://charts.youtube.com/youtubei/v1/browse?alt=json&key=AIzaSyCzEW7JUJdSql0-2V4tHUb6laYm4iAE_dM\",\"sourceName\":\"YouTube Music Trending US\",\"method\":\"POST\",\"contentType\":\"application/json; charset=utf-8\",\"body\":{\"browseId\":\"FEmusic_analytics_charts_home\",\"context\":{\"capabilities\":{},\"client\":{\"clientName\":\"WEB_MUSIC_ANALYTICS\",\"clientVersion\":\"0.2\",\"experimentIds\":[],\"experimentsToken\":\"\",\"gl\":\"US\",\"hl\":\"en\",\"theme\":\"MUSIC\"},\"request\":{\"internalExperimentFlags\":[]}},\"query\":\"chart_params_type=WEEK&perspective=CHART&flags=viral_video_chart&selected_chart=TRACKS&chart_params_id=weekly:0:0:us\"},\"itemsPath\":\"contents.sectionListRenderer.contents[0].musicAnalyticsSectionRenderer.content.videos[1].videoViews\",\"externalIdPath\":\"id\",\"rankPath\":\"chartEntryMetadata.currentPosition\",\"titlePath\":\"title|name\",\"urlTemplate\":\"https://www.youtube.com/watch?v={id}\",\"summaryPath\":\"channelName|title\",\"imagePath\":\"thumbnail.thumbnails[4].url|thumbnail.thumbnails[2].url|thumbnail.thumbnails[0].url\",\"authorPath\":\"artists[0].name|channelName\",\"rawHeatTextPath\":\"chartEntryMetadata.currentPosition\",\"metricPaths\":{\"position\":\"chartEntryMetadata.currentPosition\",\"durationSeconds\":\"videoDuration\"},\"headers\":{\"Accept\":\"application/json\",\"Referer\":\"https://charts.youtube.com/\",\"User-Agent\":\"Mozilla/5.0\"}}"),
                source("douyin-hot", "douyin", "domestic", "抖音热榜", "adapter", "restricted", true, "https://www.douyin.com/", "{}"),
                source("kuaishou-hot", "kuaishou", "domestic", "快手热榜", "adapter", "restricted", true, "https://www.kuaishou.com/", "{}"),
                source("xiaohongshu-hot", "xiaohongshu", "domestic", "小红书热点", "adapter", "restricted", true, "https://www.xiaohongshu.com/", "{\"workerCommandKey\":\"xiaohongshu-hot\"}"),
                source("51cto-recommend", "51cto", "domestic", "51CTO推荐榜", "json", "requires_auth", true, "https://api-media.51cto.com/index/index/recommend", "{\"apiUrl\":\"https://api-media.51cto.com/index/index/recommend\",\"sourceName\":\"51CTO推荐榜\",\"itemsPath\":\"data|list|items\",\"externalIdPath\":\"id|articleId|url\",\"titlePath\":\"title\",\"urlPath\":\"url\",\"summaryPath\":\"summary|description\",\"imagePath\":\"cover|image\",\"publishedAtPath\":\"publishTime|createdAt\"}"),
                source("ngabbs-hot", "ngabbs", "domestic", "NGA热帖", "json", "candidate", false, "https://ngabbs.com/", "{\"apiUrl\":\"https://ngabbs.com/nuke.php?__lib=load_topic&__act=load_topic_reply_ladder2&opt=1&all=1\",\"sourceName\":\"NGA热帖\",\"method\":\"POST\",\"contentType\":\"application/x-www-form-urlencoded; charset=utf-8\",\"formBody\":{\"__output\":\"14\"},\"itemsPath\":\"result[0]|data.result[0]\",\"externalIdPath\":\"tid\",\"titlePath\":\"subject\",\"urlTemplate\":\"https://bbs.nga.cn{tpcurl}\",\"summaryPath\":\"author\",\"authorPath\":\"author\",\"hotPath\":\"replies\",\"rawHeatTextPath\":\"replies\",\"metricPaths\":{\"replies\":\"replies\"},\"publishedAtPath\":\"postdate\",\"headers\":{\"Referer\":\"https://ngabbs.com/\",\"Accept-Language\":\"zh-Hans-CN;q=1\",\"X-User-Agent\":\"NGA_skull/7.3.1(iPhone13,2;iOS 17.2.1)\"}}")
        );
    }

    private ProbeSource source(String sourceKey, String platformKey, String region, String sourceName, String collectMode, String status, boolean authRequired, String homeUrl, String rawConfigJson) {
        return new ProbeSource(sourceKey, platformKey, region, sourceName, collectMode, status, authRequired, homeUrl, rawConfigJson);
    }

    private void printResults(List<ProbeResult> results) {
        System.out.println("sourceKey|platformKey|collectMode|region|pool|itemCount|latencyMillis|blockedStage|errorCode|message|dependencyNeeded|riskLevel|nextAction");
        for (ProbeResult result : results) {
            System.out.println(String.join("|",
                    result.sourceKey(),
                    result.platformKey(),
                    result.collectMode(),
                    result.region(),
                    result.pool(),
                    String.valueOf(result.itemCount()),
                    String.valueOf(result.latencyMillis()),
                    result.blockedStage(),
                    result.errorCode(),
                    oneLine(result.message()),
                    String.valueOf(result.dependencyNeeded()),
                    result.riskLevel(),
                    oneLine(result.nextAction())
            ));
        }
    }

    private String oneLine(String value) {
        return value == null ? "" : value.replace('\n', ' ').replace('\r', ' ').replace('|', '/');
    }

    private record ProbeSource(
            String sourceKey,
            String platformKey,
            String region,
            String sourceName,
            String collectMode,
            String status,
            boolean authRequired,
            String homeUrl,
            String rawConfigJson
    ) {
    }

    private record ProbeResult(
            String sourceKey,
            String platformKey,
            String region,
            String collectMode,
            String pool,
            int itemCount,
            long latencyMillis,
            String blockedStage,
            String errorCode,
            String message,
            boolean dependencyNeeded,
            String nextAction,
            String riskLevel
    ) {
    }
}
