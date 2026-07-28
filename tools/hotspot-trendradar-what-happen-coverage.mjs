#!/usr/bin/env node

import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const referenceRoot = "/Users/burningice/Desktop/热点";
const trendRadarRoot = path.join(referenceRoot, "TrendRadar-6.10.0");
const whatHappenRoot = path.join(referenceRoot, "what-happen-1.0.1");
const catalogPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json",
);
const snapshotPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/trendradar-what-happen-coverage.snapshot.json",
);
const applyChanges = process.argv.includes("--apply");
const checkOnly = process.argv.includes("--check");

const PLATFORM_ID_BASE = 1_115_000_000_000_000n;
const CHANNEL_ID_BASE = 1_116_000_000_000_000n;
const ID_RANGE = 800_000_000_000n;

function sha256(value) {
  return crypto.createHash("sha256").update(String(value ?? "")).digest("hex");
}

function stableId(identity, base, occupied) {
  let offset = BigInt(`0x${sha256(identity).slice(0, 15)}`) % ID_RANGE;
  let candidate = Number(base + offset);
  while (occupied.has(candidate)) {
    offset = (offset + 1n) % ID_RANGE;
    candidate = Number(base + offset);
  }
  occupied.add(candidate);
  return candidate;
}

function readJson(filePath) {
  return JSON.parse(fs.readFileSync(filePath, "utf8"));
}

function catalogHash(catalog) {
  return sha256(JSON.stringify({
    schemaVersion: catalog.schemaVersion,
    platforms: catalog.platforms,
    channels: catalog.channels,
  }));
}

function platformSeed(platformKey, platformName, homeUrl, platformType, aliases, sortWeight) {
  return {
    f_id: 0,
    f_home_url: homeUrl,
    f_meta_json: {
      sourceClassification: {
        method: "channel_aggregate",
        categoryKeys: platformKey === "qq-music" ? ["music"] : ["social", "technology"],
      },
    },
    f_alias_json: aliases,
    f_heat_weight: 0.95,
    f_sort_weight: sortWeight,
    f_platform_key: platformKey,
    f_platform_name: platformName,
    f_platform_type: platformType,
    f_default_region: "domestic",
    f_default_language: "zh-CN",
    f_default_timezone: "Asia/Shanghai",
    f_lifecycle_status: "active",
  };
}

const PLATFORM_SEEDS = [
  platformSeed("fishpi", "摸鱼派", "https://fishpi.cn/hot", "community", ["FishPi"], 16_120),
  platformSeed("qq-music", "QQ 音乐", "https://y.qq.com/", "media", ["QQ音乐", "QQ Music"], 16_121),
];

function executableChannel({
  platformKey,
  channelKey,
  channelName,
  description,
  sourceKind,
  collectMode,
  adapterCode,
  sourceUrl,
  homeUrl,
  config,
  inspirationType = "article",
  hotlistEnabled = false,
  primaryHotlist = false,
  lifecycleStatus = "active",
  authMode = "none",
  heatWeight = 1,
  refreshSeconds = 600,
  priority = 500,
  catalogOnly = false,
  catalogReason = "",
}) {
  const normalizedConfig = {
    schemaVersion: "inspiration-channel-v1",
    sourceKind,
    sourceName: channelName,
    hotlistEnabled,
    subscriptionEnabled: false,
    ...config,
  };
  return {
    platformKey,
    seed: {
      f_id: 0,
      f_home_url: homeUrl,
      f_priority: priority,
      f_auth_mode: authMode,
      f_meta_json: {
        ...(catalogOnly ? { catalogOnly: true, catalogReason } : {}),
        heatCredibility: hotlistEnabled ? 0.97 : 0.85,
        sourceClassification: {
          confidence: "high",
          categoryKeys: inspirationType === "audio"
            ? ["music"]
            : inspirationType === "social"
              ? ["social"]
              : ["general"],
        },
      },
      f_entry_type: "executable_channel",
      f_followable: hotlistEnabled,
      f_source_url: sourceUrl,
      f_channel_key: channelKey,
      f_config_hash: sha256(JSON.stringify(normalizedConfig)),
      f_config_json: normalizedConfig,
      f_heat_weight: heatWeight,
      f_platform_id: 0,
      f_sort_weight: priority,
      f_source_kind: sourceKind,
      f_adapter_code: adapterCode,
      f_channel_name: channelName,
      f_collect_mode: collectMode,
      f_source_scope: "system",
      f_config_status: "ready",
      f_collect_policy: hotlistEnabled ? "always" : "manual",
      f_compliance_json: {
        reasonCode: catalogReason || (hotlistEnabled ? "items_parsed" : "catalog_capability_registered"),
      },
      f_hotlist_enabled: hotlistEnabled,
      f_icon_source_url: null,
      f_manual_required: false,
      f_region_override: null,
      f_source_url_hash: sourceUrl ? sha256(sourceUrl) : null,
      f_icon_storage_key: null,
      f_lifecycle_status: lifecycleStatus,
      f_template_version: "none",
      f_compliance_status: "allowed",
      f_language_override: null,
      f_timezone_override: null,
      f_is_primary_hotlist: primaryHotlist,
      f_channel_description: description,
      f_template_channel_id: null,
      f_subscription_enabled: false,
      f_template_schema_json: {},
      f_config_schema_version: "inspiration-channel-v1",
      f_credential_profile_key: "none",
      f_manual_required_reason: "none",
      f_instance_parameter_hash: null,
      f_refresh_interval_seconds: refreshSeconds,
      f_recommended_inspiration_type: inspirationType,
      f_subscription_catalog_visible: false,
    },
  };
}

function catalogOnlyChannel(options) {
  return executableChannel({
    lifecycleStatus: "paused",
    priority: 900,
    refreshSeconds: 3600,
    catalogOnly: true,
    catalogReason: "non_product_reference_capability",
    ...options,
  });
}

const hupuApi = "https://games.mobileapi.hupu.com/3/8.2.17/bplbffapi/device/v1/nav/content?clientId=140818&deviceId=xxx&time_zone=Asia/Shanghai";
const hupuMatches = [
  ["lol", "英雄联盟赛事", "20"],
  ["international-football", "国际足球赛事", "18"],
  ["nba", "NBA 赛事", "16"],
  ["cba", "CBA 赛事", "17"],
  ["china-football", "中国足球赛事", "19"],
  ["kog", "王者荣耀赛事", "21"],
  ["valorant", "无畏契约赛事", "22"],
  ["cs2", "CS2 赛事", "23"],
  ["sports", "综合体育赛事", "24"],
].map(([suffix, name, pageId], index) => catalogOnlyChannel({
  platformKey: "hupu",
  channelKey: `what-happen-hupu-${suffix}-matches`,
  channelName: name,
  description: `虎扑${name}日程能力，登记供后续赛事产品使用，不进入热点热榜或订阅目录。`,
  sourceKind: "json",
  collectMode: "json",
  adapterCode: "generic_json",
  sourceUrl: `${hupuApi}&pageId=${pageId}`,
  homeUrl: "https://www.hupu.com/",
  priority: 920 + index,
  config: {
    apiUrl: `${hupuApi}&pageId=${pageId}`,
    itemsPath: "result.components[?code=match].data.matchInfo",
    externalIdPath: "matchId|matchStartTimeStamp",
    titlePath: "matchName",
    summaryPath: "matchStatusDesc",
    publishedAtPath: "matchStartTimeStamp",
  },
}));

const stockScreenerApi = "https://stock.xueqiu.com/v5/stock/screener/quote/list.json?page=1&size=50&order_by=percent";
const stockMarkets = [
  ["sha", "沪 A 股涨跌幅榜", "sha", "ZH"],
  ["shb", "沪 B 股涨跌幅榜", "shb", "ZH"],
  ["sza", "深 A 股涨跌幅榜", "sza", "ZH"],
  ["szb", "深 B 股涨跌幅榜", "szb", "ZH"],
  ["cyb", "创业板涨跌幅榜", "cyb", "ZH"],
  ["zxb", "中小板涨跌幅榜", "zxb", "ZH"],
  ["hk", "港股涨跌幅榜", "hk", "HK"],
  ["us", "美股涨跌幅榜", "us", "US"],
].map(([suffix, name, type, market], index) => catalogOnlyChannel({
  platformKey: "xueqiu",
  channelKey: `what-happen-xueqiu-${suffix}-ranking`,
  channelName: name,
  description: `${name}属于证券行情能力，登记但不作为热点热榜或 RSS 订阅展示。`,
  sourceKind: "json",
  collectMode: "json",
  adapterCode: "generic_json",
  sourceUrl: `${stockScreenerApi}&type=${type}&market=${market}&order=desc`,
  homeUrl: "https://xueqiu.com/hq",
  authMode: "preflight_cookie",
  priority: 950 + index,
  config: {
    apiUrl: stockScreenerApi,
    queryParams: { type, market, order: "desc" },
    preflightUrl: "https://xueqiu.com/hq",
    itemsPath: "data.list",
    externalIdPath: "symbol",
    titlePath: "name",
    urlTemplate: "https://xueqiu.com/S/{symbol}",
    hotPath: "percent",
    metricPaths: {
      current: "current",
      change: "chg",
      percent: "percent",
      marketCapital: "market_capital",
    },
  },
}));

const CHANNEL_SEEDS = [
  catalogOnlyChannel({
    platformKey: "fishpi",
    channelKey: "what-happen-fishpi-hot",
    channelName: "热门文章",
    description: "摸鱼派热门文章当前要求登录态，保留受限能力登记，不进入热榜或订阅目录。",
    sourceKind: "html",
    collectMode: "html",
    adapterCode: "generic_html",
    sourceUrl: "https://fishpi.cn/hot",
    homeUrl: "https://fishpi.cn/hot",
    authMode: "cookie",
    lifecycleStatus: "restricted",
    catalogReason: "source_requires_login",
    config: { pageUrl: "https://fishpi.cn/hot", requiresLogin: true, requiresCookie: true },
  }),
  catalogOnlyChannel({
    platformKey: "51cto",
    channelKey: "what-happen-51cto-latest",
    channelName: "最新资讯",
    description: "51CTO 首页资讯时间线，登记供后续资讯流使用，不与现有推荐热榜重复展示。",
    sourceKind: "html",
    collectMode: "html",
    adapterCode: "generic_html",
    sourceUrl: "https://www.51cto.com/",
    homeUrl: "https://www.51cto.com/",
    config: { pageUrl: "https://www.51cto.com/", itemSelector: ".list_details > *", titleSelector: "a", urlSelector: "a" },
  }),
  executableChannel({
    platformKey: "qq-music",
    channelKey: "qq-music-popularity-index",
    channelName: "流行指数榜",
    description: "QQ 音乐巅峰榜流行指数，按官方榜单顺序展示。",
    sourceKind: "json",
    collectMode: "json",
    adapterCode: "generic_json",
    sourceUrl: "https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg?topid=4&page=detail&type=top&song_begin=0&song_num=30&format=json",
    homeUrl: "https://y.qq.com/n/ryqq/toplist/4",
    inspirationType: "audio",
    hotlistEnabled: true,
    primaryHotlist: true,
    priority: 340,
    refreshSeconds: 900,
    config: {
      apiUrl: "https://c.y.qq.com/v8/fcg-bin/fcg_v8_toplist_cp.fcg?topid=4&page=detail&type=top&song_begin=0&song_num=30&format=json",
      referer: "https://y.qq.com/",
      itemsPath: "songlist",
      externalIdPath: "data.songmid|data.songid",
      titlePath: "data.songname",
      urlTemplate: "https://y.qq.com/n/ryqq/songDetail/{data.songmid}",
      imageUrlTemplate: "https://y.gtimg.cn/music/photo_new/T002R300x300M000{data.albummid}.jpg?max_age=2592000",
      summaryPath: "data.albumname",
      authorPath: "data.singer[0].name",
      hotPath: "Franking_value|cur_count",
      rawHeatTextPath: "Franking_value|cur_count",
      metricPaths: { popularity: "Franking_value", currentCount: "cur_count", previousCount: "old_count" },
    },
  }),
  catalogOnlyChannel({
    platformKey: "pcbeta",
    channelKey: "what-happen-pcbeta-windows-11-deprecated",
    channelName: "Windows 11 旧版块",
    description: "远景论坛旧 Windows 11 RSS 版块已不存在，保留停用登记用于解释参考项目差异。",
    sourceKind: "rss",
    collectMode: "rss",
    adapterCode: "generic_rss",
    sourceUrl: "https://bbs.pcbeta.com/forum.php?mod=rss&fid=521&auth=0",
    homeUrl: "https://bbs.pcbeta.com/",
    lifecycleStatus: "disabled",
    catalogReason: "upstream_forum_not_found",
    config: { feedUrl: "https://bbs.pcbeta.com/forum.php?mod=rss&fid=521&auth=0", feedKind: "subscription" },
  }),
  ...hupuMatches,
  catalogOnlyChannel({
    platformKey: "dongchedi",
    channelKey: "what-happen-dongchedi-news",
    channelName: "最新资讯",
    description: "懂车帝资讯页当前返回登录要求，保留受限能力登记，不进入热榜或订阅目录。",
    sourceKind: "html",
    collectMode: "html",
    adapterCode: "generic_html",
    sourceUrl: "https://www.dongchedi.com/news",
    homeUrl: "https://www.dongchedi.com/news",
    lifecycleStatus: "restricted",
    catalogReason: "source_requires_login",
    config: { pageUrl: "https://www.dongchedi.com/news", requiresLogin: true },
  }),
  catalogOnlyChannel({
    platformKey: "autohome",
    channelKey: "what-happen-autohome-latest",
    channelName: "最新资讯",
    description: "汽车之家最新资讯时间线，登记供后续资讯流使用，不进入热点热榜或订阅目录。",
    sourceKind: "html",
    collectMode: "html",
    adapterCode: "generic_html",
    sourceUrl: "https://www.autohome.com.cn/all/",
    homeUrl: "https://www.autohome.com.cn/all/",
    config: { pageUrl: "https://www.autohome.com.cn/all/", itemSelector: "li[data-artidanchor]", titleSelector: "h3", urlSelector: "a" },
  }),
  executableChannel({
    platformKey: "autohome",
    channelKey: "autohome-hot-ranking",
    channelName: "热度榜",
    description: "汽车之家官方综合热度榜，按官方 order 指标排序。",
    sourceKind: "json",
    collectMode: "json",
    adapterCode: "generic_json",
    sourceUrl: "https://content.api.autohome.com.cn/pc/rank/list?size=50&ranktype=1",
    homeUrl: "https://www.autohome.com.cn/",
    hotlistEnabled: true,
    priority: 398,
    refreshSeconds: 600,
    config: {
      apiUrl: "https://content.api.autohome.com.cn/pc/rank/list?size=50&ranktype=1",
      itemsPath: "result",
      externalIdPath: "bizId",
      titlePath: "title",
      urlPath: "url",
      summaryPath: "subtitle",
      hotPath: "order",
      rawHeatTextPath: "order",
      metricPaths: { heat: "order" },
    },
  }),
  catalogOnlyChannel({
    platformKey: "10jqka",
    channelKey: "what-happen-10jqka-news",
    channelName: "要闻",
    description: "同花顺公开要闻时间线，登记供后续资讯流使用，不进入热点热榜或订阅目录。",
    sourceKind: "json",
    collectMode: "json",
    adapterCode: "generic_json",
    sourceUrl: "https://news.10jqka.com.cn/tapp/news/push/stock/?page=1&tag=&track=website&pagesize=50",
    homeUrl: "https://news.10jqka.com.cn/",
    config: {
      apiUrl: "https://news.10jqka.com.cn/tapp/news/push/stock/?page=1&tag=&track=website&pagesize=50",
      itemsPath: "data.list",
      externalIdPath: "id",
      titlePath: "title",
      urlPath: "url",
      summaryPath: "digest",
      publishedAtPath: "rtime",
    },
  }),
  catalogOnlyChannel({
    platformKey: "xueqiu",
    channelKey: "what-happen-xueqiu-hot-stocks",
    channelName: "热门股票",
    description: "雪球热门股票属于证券行情能力，登记但不作为热点热榜或 RSS 订阅展示。",
    sourceKind: "json",
    collectMode: "json",
    adapterCode: "generic_json",
    sourceUrl: "https://stock.xueqiu.com/v5/stock/hot_stock/list.json?size=30&_type=10&type=10",
    homeUrl: "https://xueqiu.com/hq",
    authMode: "preflight_cookie",
    priority: 949,
    config: {
      apiUrl: "https://stock.xueqiu.com/v5/stock/hot_stock/list.json?size=30&_type=10&type=10",
      preflightUrl: "https://xueqiu.com/hq",
      itemsPath: "data.items",
      externalIdPath: "code",
      titlePath: "name",
      urlTemplate: "https://xueqiu.com/S/{code}",
      hotPath: "percent",
      metricPaths: { percent: "percent", exchange: "exchange" },
    },
  }),
  ...stockMarkets,
];

const TREND_RADAR_MAPPINGS = [
  ["toutiao", "今日头条", "toutiao-hot", "exact_existing"],
  ["baidu", "百度热搜", "baidu-hot-search", "exact_existing"],
  ["wallstreetcn-hot", "华尔街见闻", "wallstreetcn-hot", "exact_existing"],
  ["thepaper", "澎湃新闻", "thepaper-hot", "exact_existing"],
  ["bilibili-hot-search", "哔哩哔哩热搜", "bilibili-hot-search", "exact_existing"],
  ["cls-hot", "财联社热门", "cls-hot", "exact_existing"],
  ["ifeng", "凤凰网", "ifeng-hot", "exact_existing"],
  ["tieba", "百度贴吧", "tieba-hot", "exact_existing"],
  ["weibo", "微博", "weibo-hot", "exact_existing"],
  ["douyin", "抖音", "douyin-hot", "exact_existing"],
  ["zhihu", "知乎", "zhihu-hot", "exact_existing"],
  ["hacker-news", "Hacker News", "rsshub-hacker-news-ff181f934caa", "equivalent_existing"],
  ["ruanyifeng", "阮一峰的网络日志", "catalog-rss-ruanyifeng-com-ruanyifeng-com-blog-atom-xml-aa043487fcbe", "exact_existing"],
  ["yahoo-finance", "雅虎财经", "catalog-rss-yahoo-finance-finance-yahoo-com-news-rssindex-2a85ebb481fe", "exact_existing"],
];

const WHAT_HAPPEN_MAPPINGS = [
  ["zhihu", "知乎热榜", "zhihu-hot", "exact_existing"],
  ["weibo", "微博热搜", "weibo-hot", "exact_existing"],
  ["baidu", "百度热搜", "baidu-hot-search", "exact_existing"],
  ["douyin", "抖音热搜", "douyin-hot", "exact_existing"],
  ["kuaishou", "快手热搜", "kuaishou-hot", "exact_existing"],
  ["toutiao", "今日头条", "toutiao-hot", "exact_existing"],
  ["github", "GitHub 趋势", "github-trending", "exact_existing"],
  ["_36kr", "36氪快讯", "36kr-quick", "exact_existing"],
  ["ithome", "IT之家资讯", "catalog-rss-ithome-ithome-com-rss-ed4ee3f43342", "equivalent_existing"],
  ["solidot", "Solidot 最新文章", "catalog-rss-solidot-solidot-org-index-rss-bc4b67f98121", "equivalent_existing"],
  ["v2ex", "V2EX 分享", "v2ex-share", "exact_existing"],
  ["coolapk", "酷安今日最热", "coolapk-hot", "exact_existing"],
  ["juejin", "掘金热门文章", "juejin-hot", "exact_existing"],
  ["csdn", "CSDN 热榜", "csdn-hot", "exact_existing"],
  ["sspai", "少数派热门文章", "sspai-hot", "exact_existing"],
  ["fishpi", "摸鱼派热门文章", "what-happen-fishpi-hot", "added_catalog_only"],
  ["_51cto", "51CTO 最新资讯", "what-happen-51cto-latest", "added_catalog_only"],
  ["nowcoder", "牛客热搜", "nowcoder-hot", "exact_existing"],
  ["jin10", "金十数据", "jin10-flash", "exact_existing"],
  ["linuxdo_hot", "LINUX DO 热门", null, "reference_registration_invalid"],
  ["linuxdo_latest", "LINUX DO 最新", null, "reference_registration_invalid"],
  ["thepaper", "澎湃新闻", "thepaper-hot", "exact_existing"],
  ["tieba", "百度贴吧", "tieba-hot", "exact_existing"],
  ["kaopu", "靠谱新闻", "kaopu-news", "exact_existing"],
  ["cankaoxiaoxi", "参考消息", "cankaoxiaoxi-latest", "exact_existing"],
  ["zaobao", "联合早报", "rsshub-rsshub-zaobao-realtime-b7498f078470", "equivalent_existing"],
  ["hupu", "虎扑热帖", "hupu-hot-posts", "exact_existing"],
  ["b_hot_search", "哔哩哔哩热搜", "bilibili-hot-search", "exact_existing"],
  ["b_hot_video", "哔哩哔哩热门视频", "bilibili-hot", "exact_existing"],
  ["b_rank", "哔哩哔哩排行榜", "bilibili-ranking", "exact_existing"],
  ["douban", "豆瓣热影", "douban-hot-movies", "exact_existing"],
  ["bd_tv", "百度热剧", "catalog-hot-baidu-tv-ranking-a9564fa95294", "exact_existing"],
  ["kugou", "酷狗音乐飙升榜", "catalog-hot-kugou-music-ranking-c65999f15c7e", "exact_existing"],
  ["qq_music", "QQ 音乐流行指数榜", "qq-music-popularity-index", "added_active_hotlist"],
  ["sputniknewscn", "俄罗斯卫星通讯社", "rsshub-top-news-sputnik-news-c61f18351d5e", "equivalent_existing"],
  ["guoheboke", "过河博客", null, "reference_registration_invalid"],
  ["smzdm", "什么值得买", null, "reference_registration_invalid"],
  ["pcbeta_windows", "远景论坛 Windows 11", "catalog-rss-pcbeta-bbs-pcbeta-com-forum-php-auth-0-fid-563-mod-rss-12415ba6f5ee", "exact_existing"],
  ["pcbeta_win11", "远景论坛旧版块", "what-happen-pcbeta-windows-11-deprecated", "added_catalog_only"],
  ["hupu_lol", "英雄联盟赛事", "what-happen-hupu-lol-matches", "added_catalog_only"],
  ["hupu_fifa", "国际足球赛事", "what-happen-hupu-international-football-matches", "added_catalog_only"],
  ["hupu_nba", "NBA 赛事", "what-happen-hupu-nba-matches", "added_catalog_only"],
  ["hupu_cba", "CBA 赛事", "what-happen-hupu-cba-matches", "added_catalog_only"],
  ["hupu_csl", "中国足球赛事", "what-happen-hupu-china-football-matches", "added_catalog_only"],
  ["hupu_kog", "王者荣耀赛事", "what-happen-hupu-kog-matches", "added_catalog_only"],
  ["hupu_valorant", "无畏契约赛事", "what-happen-hupu-valorant-matches", "added_catalog_only"],
  ["hupu_ewcsports", "CS2 赛事", "what-happen-hupu-cs2-matches", "added_catalog_only"],
  ["hupu_sports", "综合体育赛事", "what-happen-hupu-sports-matches", "added_catalog_only"],
  ["dcd_hot", "懂车帝热搜", "dongchedi-hot", "exact_existing"],
  ["dcd_news", "懂车帝资讯", "what-happen-dongchedi-news", "added_catalog_only"],
  ["autohome", "汽车之家资讯", "what-happen-autohome-latest", "added_catalog_only"],
  ["autohome_hot", "汽车之家热度榜", "autohome-hot-ranking", "added_active_hotlist"],
  ["autohome_article", "汽车之家文章榜", "catalog-hot-autohome-article-ranking-4f994b05a67f", "exact_existing"],
  ["autohome_video", "汽车之家视频榜", "catalog-hot-autohome-video-ranking-466a1d3b40c6", "exact_existing"],
  ["wallstreetcn_hot", "华尔街见闻热榜", "wallstreetcn-hot", "exact_existing"],
  ["wallstreetcn_live", "华尔街见闻直播", "wallstreetcn-quick", "exact_existing"],
  ["wallstreetcn_news", "华尔街见闻新闻", "wallstreetcn-news", "exact_existing"],
  ["jqka", "同花顺要闻", "what-happen-10jqka-news", "added_catalog_only"],
  ["cls_telegraph", "财联社电报", "cls-telegraph", "exact_existing"],
  ["gelonghui", "格隆汇", "gelonghui-events", "exact_existing"],
  ["hotstock", "雪球热门股票", "what-happen-xueqiu-hot-stocks", "added_catalog_only"],
  ["stock_sha", "沪 A 股涨跌幅榜", "what-happen-xueqiu-sha-ranking", "added_catalog_only"],
  ["stock_shb", "沪 B 股涨跌幅榜", "what-happen-xueqiu-shb-ranking", "added_catalog_only"],
  ["stock_sza", "深 A 股涨跌幅榜", "what-happen-xueqiu-sza-ranking", "added_catalog_only"],
  ["stock_szb", "深 B 股涨跌幅榜", "what-happen-xueqiu-szb-ranking", "added_catalog_only"],
  ["stock_cyb", "创业板涨跌幅榜", "what-happen-xueqiu-cyb-ranking", "added_catalog_only"],
  ["stock_zxb", "中小板涨跌幅榜", "what-happen-xueqiu-zxb-ranking", "added_catalog_only"],
  ["stock_hk", "港股涨跌幅榜", "what-happen-xueqiu-hk-ranking", "added_catalog_only"],
  ["stock_us", "美股涨跌幅榜", "what-happen-xueqiu-us-ranking", "added_catalog_only"],
];

function extractTrendRadarIds() {
  const source = fs.readFileSync(path.join(trendRadarRoot, "config/config.yaml"), "utf8");
  return [...source.matchAll(/^\s{4}- id: "([^"]+)"/gmu)].map((match) => match[1]);
}

function extractWhatHappenRegistrations() {
  const source = fs.readFileSync(path.join(whatHappenRoot, "server/plugins/init-apis.ts"), "utf8");
  return [...source.matchAll(/registerApi\('([^']+)',\s*apis\.([A-Za-z0-9_]+)\)/gu)]
    .map((match) => ({ key: match[1], handler: match[2] }));
}

function extractWhatHappenExports() {
  const source = fs.readFileSync(path.join(whatHappenRoot, "server/apis/index.ts"), "utf8");
  const exports = new Set();
  for (const match of source.matchAll(/export\s*\{([^}]+)\}/gsu)) {
    for (const token of match[1].split(",")) {
      const name = token.trim().split(/\s+as\s+/u)[1] || token.trim().split(/\s+as\s+/u)[0];
      if (/^[A-Za-z_$][A-Za-z0-9_$]*$/u.test(name)) exports.add(name);
    }
  }
  return exports;
}

function ensureReferenceShape() {
  const trendIds = extractTrendRadarIds();
  const expectedTrendIds = TREND_RADAR_MAPPINGS.map(([key]) => key);
  if (JSON.stringify(trendIds) !== JSON.stringify(expectedTrendIds)) {
    throw new Error(`TrendRadar source drift: expected=${expectedTrendIds.length}, actual=${trendIds.length}`);
  }
  const registrations = extractWhatHappenRegistrations();
  if (registrations.length !== WHAT_HAPPEN_MAPPINGS.length) {
    throw new Error(`What Happen registration drift: expected=${WHAT_HAPPEN_MAPPINGS.length}, actual=${registrations.length}`);
  }
  const mappedKeys = WHAT_HAPPEN_MAPPINGS.map(([key]) => key);
  if (JSON.stringify(registrations.map((item) => item.key)) !== JSON.stringify(mappedKeys)) {
    throw new Error("What Happen registration order or key set changed");
  }
  const exports = extractWhatHappenExports();
  const invalid = registrations.filter((item) => !exports.has(item.handler)).map((item) => item.key);
  const expectedInvalid = WHAT_HAPPEN_MAPPINGS
    .filter(([, , , status]) => status === "reference_registration_invalid")
    .map(([key]) => key);
  if (JSON.stringify(invalid) !== JSON.stringify(expectedInvalid)) {
    throw new Error(`What Happen handler validity drift: ${invalid.join(",")}`);
  }
  return { trendIds, registrations, invalid };
}

function applyCatalogAdditions(catalog) {
  const occupiedPlatformIds = new Set(catalog.platforms.map((item) => item.f_id));
  const occupiedChannelIds = new Set(catalog.channels.map((item) => item.f_id));
  const platformsByKey = new Map(catalog.platforms.map((item) => [item.f_platform_key, item]));
  const channelsByKey = new Map(catalog.channels.map((item) => [item.f_channel_key, item]));
  const insertedPlatforms = [];
  const insertedChannels = [];

  for (const seed of PLATFORM_SEEDS) {
    if (platformsByKey.has(seed.f_platform_key)) continue;
    const platform = {
      ...seed,
      f_id: stableId(`platform:${seed.f_platform_key}`, PLATFORM_ID_BASE, occupiedPlatformIds),
    };
    catalog.platforms.push(platform);
    platformsByKey.set(platform.f_platform_key, platform);
    insertedPlatforms.push(platform.f_platform_key);
  }

  for (const definition of CHANNEL_SEEDS) {
    if (channelsByKey.has(definition.seed.f_channel_key)) continue;
    const platform = platformsByKey.get(definition.platformKey);
    if (!platform) throw new Error(`Missing platform for ${definition.seed.f_channel_key}`);
    const channel = {
      ...definition.seed,
      f_id: stableId(`channel:${definition.seed.f_channel_key}`, CHANNEL_ID_BASE, occupiedChannelIds),
      f_platform_id: platform.f_id,
      f_meta_json: {
        ...definition.seed.f_meta_json,
        sourceClassification: {
          ...definition.seed.f_meta_json.sourceClassification,
          canonicalPlatformKey: platform.f_platform_key,
          canonicalPlatformName: platform.f_platform_name,
        },
      },
    };
    catalog.channels.push(channel);
    channelsByKey.set(channel.f_channel_key, channel);
    insertedChannels.push(channel.f_channel_key);
  }
  catalog.catalogHash = catalogHash(catalog);
  const expected = expectedAdditionKeys();
  return {
    addedPlatforms: expected.platforms,
    addedChannels: expected.channels,
    insertedPlatforms,
    insertedChannels,
  };
}

function assertExistingRowsUnchanged(before, after) {
  const assertRows = (label, key, beforeRows, afterRows) => {
    const afterByKey = new Map(afterRows.map((row) => [row[key], row]));
    const changed = beforeRows
      .filter((row) => JSON.stringify(row) !== JSON.stringify(afterByKey.get(row[key])))
      .map((row) => row[key]);
    if (changed.length > 0) {
      throw new Error(`Protected ${label} changed: ${changed.slice(0, 10).join(",")}`);
    }
  };
  assertRows("platforms", "f_platform_key", before.platforms, after.platforms);
  assertRows("channels", "f_channel_key", before.channels, after.channels);
}

function coverageRows(mappings, project, registrationsByKey = new Map()) {
  return mappings.map(([referenceKey, referenceName, canonicalChannelKey, coverageStatus]) => ({
    project,
    referenceKey,
    referenceName,
    handler: registrationsByKey.get(referenceKey)?.handler || null,
    referenceStatus: coverageStatus === "reference_registration_invalid" ? "invalid_registration" : "valid",
    coverageStatus,
    canonicalChannelKey,
  }));
}

function buildSnapshot(catalog, sourceShape, additions) {
  const channelKeys = new Set(catalog.channels.map((item) => item.f_channel_key));
  const registrationMap = new Map(sourceShape.registrations.map((item) => [item.key, item]));
  const trendRows = coverageRows(TREND_RADAR_MAPPINGS, "TrendRadar");
  const whatRows = coverageRows(WHAT_HAPPEN_MAPPINGS, "What Happen", registrationMap);
  const validRows = [...trendRows, ...whatRows].filter((item) => item.referenceStatus === "valid");
  const missing = validRows.filter((item) => !item.canonicalChannelKey || !channelKeys.has(item.canonicalChannelKey));
  if (missing.length > 0) {
    throw new Error(`Uncovered valid reference channels: ${missing.map((item) => item.referenceKey).join(",")}`);
  }
  const oldChannelCount = catalog.channels.length - additions.addedChannels.length;
  const oldPlatformCount = catalog.platforms.length - additions.addedPlatforms.length;
  return {
    schemaVersion: "trendradar-what-happen-coverage-v1",
    referenceProjects: {
      TrendRadar: {
        configuredHotlistCount: 11,
        configuredFeedCount: 3,
        validCapabilityCount: trendRows.length,
        coveredCapabilityCount: trendRows.length,
      },
      "What Happen": {
        registeredCount: whatRows.length,
        validHandlerCount: whatRows.filter((item) => item.referenceStatus === "valid").length,
        invalidRegistrationCount: whatRows.filter((item) => item.referenceStatus !== "valid").length,
        coveredValidCapabilityCount: whatRows.filter((item) => item.referenceStatus === "valid").length,
      },
    },
    catalog: {
      platformCount: catalog.platforms.length,
      channelCount: catalog.channels.length,
      catalogHash: catalog.catalogHash,
      protectedExistingPlatformCount: oldPlatformCount,
      protectedExistingChannelCount: oldChannelCount,
      addedPlatformKeys: additions.addedPlatforms,
      addedChannelKeys: additions.addedChannels,
      addedActiveHotlistCount: additions.addedChannels.filter((key) => (
        catalog.channels.find((item) => item.f_channel_key === key)?.f_hotlist_enabled
      )).length,
      addedCatalogOnlyCount: additions.addedChannels.filter((key) => (
        catalog.channels.find((item) => item.f_channel_key === key)?.f_meta_json?.catalogOnly === true
      )).length,
    },
    coverage: [...trendRows, ...whatRows],
  };
}

function expectedAdditionKeys() {
  return {
    platforms: PLATFORM_SEEDS.map((item) => item.f_platform_key),
    channels: CHANNEL_SEEDS.map((item) => item.seed.f_channel_key),
  };
}

const sourceShape = ensureReferenceShape();
const catalog = readJson(catalogPath);
if (catalog.catalogHash !== catalogHash(catalog)) {
  throw new Error("Canonical catalog hash mismatch before reference coverage update");
}

let additions = {
  addedPlatforms: [],
  addedChannels: [],
  insertedPlatforms: [],
  insertedChannels: [],
};
if (applyChanges) {
  const protectedCatalog = structuredClone(catalog);
  additions = applyCatalogAdditions(catalog);
  assertExistingRowsUnchanged(protectedCatalog, catalog);
  fs.writeFileSync(catalogPath, `${JSON.stringify(catalog, null, 2)}\n`, "utf8");
} else {
  const expected = expectedAdditionKeys();
  const platformKeys = new Set(catalog.platforms.map((item) => item.f_platform_key));
  const channelKeys = new Set(catalog.channels.map((item) => item.f_channel_key));
  additions = {
    addedPlatforms: expected.platforms.filter((key) => platformKeys.has(key)),
    addedChannels: expected.channels.filter((key) => channelKeys.has(key)),
    insertedPlatforms: [],
    insertedChannels: [],
  };
}

const snapshot = buildSnapshot(catalog, sourceShape, additions);
const snapshotContent = `${JSON.stringify(snapshot, null, 2)}\n`;
if (checkOnly) {
  if (!fs.existsSync(snapshotPath) || fs.readFileSync(snapshotPath, "utf8") !== snapshotContent) {
    throw new Error("TrendRadar / What Happen coverage snapshot is stale");
  }
} else {
  fs.writeFileSync(snapshotPath, snapshotContent, "utf8");
}

console.log(JSON.stringify({
  applyChanges,
  checkOnly,
  platformCount: catalog.platforms.length,
  channelCount: catalog.channels.length,
  trendRadarCapabilities: TREND_RADAR_MAPPINGS.length,
  whatHappenRegistrations: WHAT_HAPPEN_MAPPINGS.length,
  whatHappenValidHandlers: WHAT_HAPPEN_MAPPINGS.filter((item) => item[3] !== "reference_registration_invalid").length,
  addedPlatformCount: snapshot.catalog.addedPlatformKeys.length,
  addedChannelCount: snapshot.catalog.addedChannelKeys.length,
  insertedPlatformCount: additions.insertedPlatforms.length,
  insertedChannelCount: additions.insertedChannels.length,
  addedActiveHotlistCount: snapshot.catalog.addedActiveHotlistCount,
  addedCatalogOnlyCount: snapshot.catalog.addedCatalogOnlyCount,
  catalogHash: catalog.catalogHash,
  snapshotPath,
}, null, 2));
