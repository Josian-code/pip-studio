package com.pip.studio.module.inspiration.service;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

/**
 * DailyHotApi 56 个路由族与生产渠道初始化映射契约。
 */
class HotspotDailyHotCoverageSeedTest {

    private static final Pattern ROUTE_ROW_PATTERN = Pattern.compile(
            "\\('([^']+)',\\s*'([^']+)',\\s*'([^']+)'\\)"
    );

    private static final Set<String> EXPECTED_ROUTES = Set.of(
            "36kr",
            "51cto",
            "52pojie",
            "acfun",
            "baidu",
            "bilibili",
            "coolapk",
            "csdn",
            "dgtle",
            "douban-group",
            "douban-movie",
            "douyin",
            "earthquake",
            "gameres",
            "geekpark",
            "genshin",
            "github",
            "guokr",
            "hackernews",
            "hellogithub",
            "history",
            "honkai",
            "hostloc",
            "hupu",
            "huxiu",
            "ifanr",
            "ithome-xijiayi",
            "ithome",
            "jianshu",
            "juejin",
            "kuaishou",
            "linuxdo",
            "lol",
            "miyoushe",
            "netease-news",
            "newsmth",
            "ngabbs",
            "nodeseek",
            "nytimes",
            "producthunt",
            "qq-news",
            "sina-news",
            "sina",
            "smzdm",
            "sspai",
            "starrail",
            "thepaper",
            "tieba",
            "toutiao",
            "v2ex",
            "weatheralarm",
            "weibo",
            "weread",
            "yystv",
            "zhihu-daily",
            "zhihu"
    );

    @Test
    void mapsAllDailyHotRoutesToExplicitPlatformChannels() throws Exception {
        String block = dailyHotBlock();
        Map<String, RouteTarget> routes = routeTargets(block);

        assertThat(routes)
                .hasSize(56)
                .containsOnlyKeys(EXPECTED_ROUTES);
        assertSoftly(softly -> routes.forEach((routeKey, target) -> {
            softly.assertThat(target.platformKey())
                    .as(routeKey + " platform")
                    .isNotBlank();
            softly.assertThat(target.channelKey())
                    .as(routeKey + " channel")
                    .isNotBlank();
        }));
    }

    @Test
    void dailyHotCoverageUsesOnlyExecutableRuntimeContracts() throws Exception {
        String block = dailyHotBlock();

        assertThat(block)
                .contains("CREATE TEMP TABLE tmp_dailyhot_platform_seed")
                .contains("CREATE TEMP TABLE tmp_dailyhot_channel_seed")
                .contains("CREATE TEMP TABLE tmp_dailyhot_channel_validation_seed")
                .contains("CREATE TEMP TABLE tmp_dailyhot_route_coverage_seed")
                .contains("route_count <> 56 OR distinct_route_count <> 56")
                .contains("channel.f_entry_type <> 'executable_channel'")
                .contains("channel.f_lifecycle_status NOT IN ('active', 'restricted')")
                .contains("channel.f_config_status <> 'ready'")
                .contains("channel.f_compliance_status <> 'allowed'")
                .contains("NOT IN ('PASS', 'PASS_WITH_FALLBACK')")
                .contains("COALESCE(channel.f_source_url, '') = ''");

        assertSoftly(softly -> Map.ofEntries(
                Map.entry("cea-earthquake-latest", "'json', false, true"),
                Map.entry("gameres-latest", "'html', false, true"),
                Map.entry("geekpark-popular", "'json', true, false"),
                Map.entry("huxiu-moment", "'json', false, true"),
                Map.entry("ifanr-buzz", "'json', false, true"),
                Map.entry("ithome-xijiayi", "'html', false, true"),
                Map.entry("lol-update-notices", "'json', false, true"),
                Map.entry("miyoushe-honkai3", "'json', false, true"),
                Map.entry("miyoushe-genshin", "'json', false, true"),
                Map.entry("miyoushe-starrail", "'json', false, true"),
                Map.entry("baidu-history-today", "'json', false, true"),
                Map.entry("hostloc-latest-fallback", "'html', true, false"),
                Map.entry("nmc-weather-alerts", "'json', false, true"),
                Map.entry("v2ex-hot-topics", "'json', true, false")
        ).forEach((channelKey, capability) -> softly.assertThat(seedRow(block, channelKey))
                .as(channelKey)
                .contains(capability)
                .containsPattern("'(?:json|html)', '(?:generic_json|generic_html)'")));
    }

    @Test
    void rankingRssKeepsSubscriptionAndHotlistCapabilitiesOnOneChannel() throws Exception {
        String block = dailyHotBlock();

        assertThat(block)
                .contains("CREATE TEMP TABLE tmp_dailyhot_dual_capability_seed")
                .contains("('zhihu', 'catalog-rss-zhihu-url-plink-anyfeeder-com-zhihu-daily-b21111cdb53b', false)")
                .doesNotContain("('52pojie', 'catalog-rss-52pojie-52pojie-cn-forum-php-mod-guide-rss-1-view-hot-4b8d00896ff8', true)")
                .contains("f_hotlist_enabled = true")
                .contains("f_subscription_enabled = true")
                .contains("f_collect_policy = 'always'")
                .contains("f_collect_mode = 'adapter'")
                .contains("f_adapter_code = 'rss_hotlist_adapter'")
                .contains("'{rankingOrder}'")
                .contains("\"feed_order\"");
    }

    @Test
    void dailyHotCoverageHasExplicitIndustryAssignments() throws Exception {
        String initSql = Files.readString(Path.of("sql/inspiration/07_init_data.sql"));

        assertThat(initSql)
                .contains("平台和渠道行业关系由统一目录元数据生成")
                .contains("channel.f_meta_json #> '{sourceClassification,categoryKeys}'")
                .contains("channel.f_meta_json -> 'routeCategories'")
                .contains("channel.f_config_json #> '{rsshubMetadata,categories}'")
                .contains("'source-catalog-classification-v1'");
    }

    private String dailyHotBlock() throws Exception {
        String initSql = Files.readString(Path.of("tools/data/hotspot-channel-reference-compiler.sql"));
        int start = initSql.indexOf("-- DailyHotApi 全量覆盖");
        int end = initSql.indexOf("-- NewsNow 补充覆盖", start);
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);
        return initSql.substring(start, end);
    }

    private Map<String, RouteTarget> routeTargets(String block) {
        int start = block.indexOf("INSERT INTO tmp_dailyhot_route_coverage_seed VALUES");
        int end = block.indexOf("WITH route_group AS", start);
        assertThat(start).isGreaterThanOrEqualTo(0);
        assertThat(end).isGreaterThan(start);

        Matcher matcher = ROUTE_ROW_PATTERN.matcher(block.substring(start, end));
        Map<String, RouteTarget> result = new LinkedHashMap<>();
        while (matcher.find()) {
            RouteTarget previous = result.put(
                    matcher.group(1),
                    new RouteTarget(matcher.group(2), matcher.group(3))
            );
            assertThat(previous)
                    .as("duplicate DailyHot route " + matcher.group(1))
                    .isNull();
        }
        return Map.copyOf(result);
    }

    private String seedRow(String block, String channelKey) {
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

    private record RouteTarget(String platformKey, String channelKey) {
    }
}
