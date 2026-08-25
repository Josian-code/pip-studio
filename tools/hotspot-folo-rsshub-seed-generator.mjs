import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import {
  isSensitiveParameter,
  semanticParameterTitle,
} from "./hotspot-parameter-semantics.mjs";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const snapshotPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/rsshub-routes.snapshot.json",
);
const foloCatalogPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/folo-channel-catalog.snapshot.json",
);
const foloCoveragePath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/folo-channel-coverage.generated.json",
);
const basePlatformLogoInventoryPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/platform-logo-inventory.json",
);
const finalPlatformLogoInventoryPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/platform-logo-final-inventory.json",
);
const referenceCompilerSqlPath = path.join(
  rootDir,
  "tools/data/hotspot-channel-reference-compiler.sql",
);
const beginMarker = "-- BEGIN GENERATED FOLO RSSHUB ROUTE CATALOG";
const endMarker = "-- END GENERATED FOLO RSSHUB ROUTE CATALOG";
const checkOnly = process.argv.includes("--check");

const PLATFORM_ID_BASE = 1_105_000_000_000_000n;
const CHANNEL_ID_BASE = 1_106_000_000_000_000n;
const RELATION_ID_BASE = 1_107_000_000_000_000n;
const FOLO_INSTANCE_CHANNEL_ID_BASE = 1_108_000_000_000_000n;
const FOLO_DIRECT_PLATFORM_ID_BASE = 1_109_000_000_000_000n;
const FOLO_DIRECT_CHANNEL_ID_BASE = 1_110_000_000_000_000n;
const FOLO_DIRECT_RELATION_ID_BASE = 1_111_000_000_000_000n;
const RSSHUB_TOP_FEED_CHANNEL_ID_BASE = 1_112_000_000_000_000n;
const ID_RANGE = 900_000_000_000n;
const MAX_CHANNEL_KEY_LENGTH = 128;
const PUBLIC_HOTLIST_POLICY_VERSION = "public-ranking-feed-v1";

const PUBLIC_HOTLIST_RSSHUB_ROUTES = [
  ["/apnews/topics/apf-topnews", "public_news_ranking", 600],
  ["/apnews/topics/trending-news", "public_news_ranking", 600],
  ["/reuters/world", "public_news_ranking", 600],
  ["/nltimes/news/top-stories", "public_news_ranking", 600],
  ["/mittrchina/hot", "public_news_ranking", 600],
  ["/infzm/hot", "public_news_ranking", 600],
  ["/readhub", "public_news_ranking", 600],
  ["/mydrivers/rank", "public_news_ranking", 600],
  ["/qianzhan/analyst/rank/week", "public_news_ranking", 1800],
  ["/qianzhan/analyst/rank", "public_news_ranking", 1800],
  ["/gelonghui/hot-article", "public_news_ranking", 600],
  ["/aisixiang/ranking/1/7", "public_news_ranking", 1800],
  ["/aisixiang/ranking/1/30", "public_news_ranking", 1800],
  ["/stcn/article/rank/yw", "public_news_ranking", 600],
  ["/hk01/hot", "public_news_ranking", 600],
  ["/wabei/hot-recommend", "public_news_ranking", 600],
  ["/cnblogs/aggsite/topdiggs", "public_popularity_ranking", 900],
  ["/iehou/weekhot", "public_popularity_ranking", 1800],
  ["/dev.to/guides", "public_trending_ranking", 900],
  ["/joshwcomeau/popular", "public_popularity_ranking", 1800],
  ["/chsi/hotnews", "public_news_ranking", 900],
  ["/tfc-taiwan/category/weekly-top-ten-rumors", "public_news_ranking", 1800],
  ["/1point3acres/thread/hot", "public_popularity_ranking", 900],
  ["/guangdiu/rank", "public_popularity_ranking", 600],
  ["/woshipm/popular/weekly", "public_popularity_ranking", 1800],
  ["/tophub/WnBe01o371", "public_popularity_ranking", 600],
  ["/ithome/ranking/24h", "public_news_ranking", 600],
  ["/ithome/ranking/7days", "public_news_ranking", 900],
  ["/coolapk/hot", "public_popularity_ranking", 600],
  ["/coolapk/hot/scb/weekly", "public_periodic_ranking", 900],
  ["/bestofjs/rankings/monthly", "public_periodic_ranking", 3600],
  ["/daily/popular", "public_popularity_ranking", 900],
  ["/dev.to/top/week", "public_popularity_ranking", 1800],
  ["/gitstar-ranking", "public_popularity_ranking", 1800],
  ["/hellogithub/ranking", "public_popularity_ranking", 1800],
  ["/pubmed/trending", "public_trending_ranking", 1800],
  ["/juejin/trending/frontend/weekly", "public_popularity_ranking", 1800],
  ["/juejin/trending/all/weekly", "public_popularity_ranking", 1800],
  ["/bilibili/weekly", "public_popularity_ranking", 1800],
  ["/makerworld/trending", "public_trending_ranking", 900],
  ["/plurk/hotlinks", "public_trending_ranking", 900],
  ["/hotukdeals/hottest", "public_popularity_ranking", 900],
  ["/yxdzqb/low", "public_popularity_ranking", 900],
  ["/yxdzqb/popular_cn", "public_popularity_ranking", 900],
  ["/douban/movie/weekly", "public_periodic_ranking", 1800],
  ["/douban/movie/weekly/tv_chinese_best_weekly", "public_periodic_ranking", 1800],
  ["/douban/book/rank", "public_periodic_ranking", 1800],
  ["/douban/book/rank/fiction", "public_periodic_ranking", 1800],
  ["/douban/event/hot/108296", "public_popularity_ranking", 900],
  ["/themoviedb/trending/tv/day/en-US", "public_trending_ranking", 900],
  ["/qq/weread/newbook", "public_periodic_ranking", 900],
  ["/qq/weread/hot_search", "public_popularity_ranking", 600],
];

const PUBLIC_HOTLIST_DIRECT_FEEDS = [
  ["https://feeds.capi24.com/v1/Search/articles/news24/TopStories/rss", "public_top_stories_feed", 600],
  ["https://feeds.breakingnews.ie/bntopstories", "public_top_stories_feed", 600],
  ["https://cbc.ca/cmlink/rss-topstories", "public_top_stories_feed", 600],
  ["https://cnbc.com/id/100003114/device/rss/rss.html", "public_top_stories_feed", 600],
  ["https://cnbc.com/id/100727362/device/rss/rss.html", "public_top_stories_feed", 600],
  ["https://esa.int/rssfeed/Our_Activities/Space_News", "public_top_stories_feed", 900],
  ["https://news.google.com/rss", "public_top_stories_feed", 600],
  ["https://huffpost.com/section/world-news/feed", "public_top_stories_feed", 600],
  ["https://timesofindia.indiatimes.com/rssfeedstopstories.cms", "public_top_stories_feed", 600],
  ["https://feeds.feedburner.com/ietopstories", "public_top_stories_feed", 600],
  ["https://feeds.feedburner.com/IrishCentral", "public_top_stories_feed", 900],
  ["https://japantimes.co.jp/feed/topstories/", "public_top_stories_feed", 600],
  ["https://nation.com.pk/rss/top-stories", "public_top_stories_feed", 600],
  ["https://feeds.feedburner.com/ndtvnews-top-stories", "public_top_stories_feed", 600],
  ["https://rss.nytimes.com/services/xml/rss/nyt/HomePage.xml", "public_top_stories_feed", 600],
  ["https://news.yahoo.com/rss/mostviewed", "public_top_stories_feed", 600],
];
const PUBLIC_HOTLIST_POLICY_SEED_COUNT =
  PUBLIC_HOTLIST_RSSHUB_ROUTES.length + PUBLIC_HOTLIST_DIRECT_FEEDS.length;
const RETIRED_PUBLIC_HOTLIST_RSSHUB_ROUTES = [
  "/github/trending/daily/any",
  "/github/trending/weekly/any",
  "/smzdm/ranking/pinlei/11/3",
  "/smzdm/ranking/pinlei/11/24",
];
const RETIRED_PUBLIC_HOTLIST_ROUTE_SQL = RETIRED_PUBLIC_HOTLIST_RSSHUB_ROUTES
  .map((route) => `'${route}'`)
  .join(", ");

const FOLO_INTERNAL_URLS = new Set([
  "folo://onboarding",
]);

const FOLO_UNRECOVERABLE_DIRECT_FEEDS = new Map([
  ["https://gapis.money/rss.xml", "域名已停放，未找到可信替代 Feed"],
  ["https://imjuya.github.io/juya-ai-daily/rss.xml", "源地址返回 404，未找到可信替代 Feed"],
  ["https://imzm.im/feed/", "源站持续返回 500，未找到可信替代 Feed"],
  ["https://werss.bestblogs.dev/feeds/MP_WXS_3540975510.atom", "源站 TLS 失败，未找到可信替代 Feed"],
  ["https://www.himiku.com/feed/", "地址返回 HTML 而不是 Feed"],
  ["https://www.jiqizhixin.com/rss", "地址返回 HTML 而不是 Feed"],
  ["https://www.yangzhiping.com/feed.xml", "源地址返回 404，未找到可信替代 Feed"],
  ["https://yyjingyan.com/index.php/feed/", "源站超时且未取得有效 Feed"],
]);

const FOLO_DIRECT_REPLACEMENTS = new Map([
  ["https://api.theblockbeats.news/v1/open-api/home-xml", "rsshub://theblockbeats/newsflash/0"],
  ["https://www.zhihu.com/rss", "rsshub://zhihu/daily"],
  ["https://the.bi/s/rawatssj2a2mog", "rsshub://caixin/weekly"],
  ["https://www.geekpark.net/rss", "rsshub://geekpark"],
  ["https://www.huxiu.com/rss/0.xml", "https://rss.huxiu.com/"],
  ["https://cn.wsj.com/rss-news-and-feeds/zh-hans", "https://feedx.net/rss/wsj.xml"],
]);

const FOLO_RSSHUB_ROUTE_ALIASES = new Map([
  ["rsshub://apnews/api/apf-topnews", "/apnews/topics/apf-topnews"],
]);

const RSSHUB_PLATFORM_KEY_OVERRIDES = new Map([
  ["genossenschaften", "genossenschaften-immo"],
]);

const RSSHUB_ROUTE_PLATFORM_OVERRIDES = [
  {
    namespaceKey: "qq",
    routePattern: /^\/qq\/weread(?:\/|$)/u,
    platformKey: "weread",
    platformName: "微信读书",
    homeUrl: "https://weread.qq.com/",
  },
];

const RSSHUB_INSTANCE_PLATFORM_OVERRIDES = new Map([
  ["rsshub://tophub/WnBe01o371", "wechat"],
]);

const FOLO_DIRECT_PLATFORM_OVERRIDES = new Map([
  ["International homepage", "ft"],
  ["MIT Technology Review", "technologyreview-com"],
  ["Obsidian Changelog", "obsidian"],
  ["TED Talks Daily", "ted"],
  ["WIRED", "wired"],
  ["三联生活周刊", "lifeweek"],
  ["吾爱破解论坛", "52pojie"],
  ["小Lin说", "youtube"],
  ["张鑫旭-鑫空间-鑫生活", "zhangxinxu-com"],
  ["律动BlockBeats", "theblockbeats"],
  ["极客公园", "geekpark"],
  ["知乎每日精选", "zhihu"],
  ["虎嗅网", "huxiu"],
  ["财联社快讯", "cls"],
  ["福利羊毛 - LINUX DO", "linuxdo"],
  ["LINUX DO - 最新话题", "linuxdo"],
  ["华尔街日报", "wsj"],
  ["Sabine Hossenfelder", "youtube"],
  ["IGN Articles", "ign"],
  ["阮一峰的网络日志", "ruanyifeng-com"],
  ["AI", "google"],
  ["The GitHub Blog", "github"],
  ["The Daily", "nyt"],
  ["a16z Podcast", "a16z"],
  ["Nautilus", "nautil"],
  ["Research & Insights", "bridgewater"],
  ["LessWrong", "lesswrong"],
  ["Blog | Phodal - A Growth Engineer", "phodal"],
  ["一天一篇经济学人(双语)", "wechat"],
  ["分享创造日报", "v2ex"],
  ["Collab Fund", "collab-fund"],
  ["Mr. Money Mustache", "mr-money-mustache"],
  ["The Memo by Howard Marks", "howard-marks"],
  ["Sam Altman", "sam-altman"],
  ["Cal Newport", "cal-newport"],
  ["Marginal REVOLUTION", "marginal-revolution"],
  ["Nassim Taleb", "nassim-taleb"],
  ["Peter Attia", "peter-attia"],
  ["Seth's Blog", "seths-blog"],
  ["Wait But Why", "wait-but-why"],
]);

const FOLO_DIRECT_PLATFORM_HOME_OVERRIDES = new Map([
  ["Collab Fund", "https://collabfund.com/"],
  ["Mr. Money Mustache", "https://www.mrmoneymustache.com/"],
  ["The Memo by Howard Marks", "https://www.oaktreecapital.com/"],
  ["Sam Altman", "https://blog.samaltman.com/"],
  ["Cal Newport", "https://calnewport.com/"],
  ["Marginal REVOLUTION", "https://marginalrevolution.com/"],
  ["Nassim Taleb", "https://nassimtaleb.org/"],
  ["Peter Attia", "https://peterattiamd.com/"],
  ["Seth's Blog", "https://seths.blog/"],
  ["Wait But Why", "https://waitbutwhy.com/"],
  ["分享创造日报", "https://www.v2ex.com/"],
  ["The GitHub Blog", "https://github.blog/"],
  ["AI", "https://blog.google/"],
  ["a16z Podcast", "https://a16z.com/"],
]);

const ADDITIONAL_PLATFORM_IDENTITIES = [
  ["cea", "中国地震局", "https://www.cea.gov.cn/"],
  ["fishpi", "摸鱼派", "https://fishpi.cn/"],
  ["gameres", "GameRes 游资网", "https://www.gameres.com/"],
  ["geekpark", "极客公园", "https://www.geekpark.net/"],
  ["hostloc", "全球主机交流", "https://www.hostloc.net/"],
  ["lol", "英雄联盟", "https://lol.qq.com/"],
  ["miyoushe", "米游社", "https://www.miyoushe.com/"],
  ["nmc", "中央气象台", "https://www.nmc.cn/"],
  ["qq-music", "QQ 音乐", "https://y.qq.com/"],
  ["v2ex", "V2EX", "https://www.v2ex.com/"],
  ["mktnews", "MKTNews", "https://mktnews.net/"],
  ["dongchedi", "懂车帝", "https://www.dongchedi.com/"],
  ["dongqiudi", "懂球帝", "https://www.dongqiudi.com/"],
  ["sputniknewscn", "卫星通讯社", "https://sputniknews.cn/"],
  ["cankaoxiaoxi", "参考消息", "https://china.cankaoxiaoxi.com/"],
  ["gelonghui", "格隆汇", "https://www.gelonghui.com/"],
  ["fastbull", "法布财经", "https://www.fastbull.com/cn/"],
  ["kaopu", "靠谱新闻", "https://kaopu.news/"],
  ["jin10", "金十数据", "https://www.jin10.com/"],
].map(([platformKey, platformName, homeUrl]) => ({
  platformKey,
  platformName,
  homeUrl,
  resolvedHost: new URL(homeUrl).hostname,
  sourceUrls: [homeUrl],
  logoSourceUrls: [],
}));

const RSSHUB_PROVIDER_CONFIG = new Map([
  ["bilibili", {
    required: [],
    optional: ["BILIBILI_COOKIE_*"],
  }],
  ["coolapk", {
    required: [],
    optional: ["ALLOW_USER_HOTLINK_TEMPLATE"],
  }],
  ["github", {
    required: ["GITHUB_ACCESS_TOKEN"],
    optional: [],
  }],
  ["pixiv", {
    required: ["PIXIV_REFRESHTOKEN"],
    optional: ["PIXIV_IMG_PROXY"],
  }],
  ["smzdm", {
    required: ["SMZDM_COOKIE"],
    optional: [],
  }],
  ["telegram", {
    required: [],
    optional: ["TELEGRAM_SESSION", "TELEGRAM_API_ID", "TELEGRAM_API_HASH"],
  }],
  ["tophub", {
    required: [],
    optional: ["TOPHUB_COOKIE"],
  }],
  ["twitter", {
    // Pip Studio's twitter/user route falls back to the public embedded timeline.
    // Credentials improve stability but are not a prerequisite for fixed user timelines.
    required: [],
    optional: [
      "TWITTER_AUTH_TOKEN",
      "TWITTER_CONSUMER_KEY",
      "TWITTER_CONSUMER_SECRET",
      "TWITTER_THIRD_PARTY_API",
    ],
  }],
  ["weibo", {
    required: [],
    optional: ["WEIBO_COOKIES"],
  }],
  ["xsijishe", {
    required: [],
    optional: ["XSIJISHE_COOKIE", "XSIJISHE_USER_AGENT"],
  }],
  ["youtube", {
    required: [],
    optional: ["YOUTUBE_KEY"],
  }],
  ["zhihu", {
    required: [],
    optional: ["ZHIHU_COOKIES"],
  }],
]);

const PARAMETER_LABELS = new Map([
  ["account", "账号"],
  ["address", "地址"],
  ["aid", "内容 ID"],
  ["app", "应用"],
  ["appid", "应用 ID"],
  ["author", "作者"],
  ["biz", "公众号 Biz"],
  ["blog", "博客"],
  ["board", "榜单"],
  ["boardid", "榜单 ID"],
  ["bookid", "图书 ID"],
  ["branch", "分支"],
  ["bvid", "视频 BV 号"],
  ["cat", "分类"],
  ["cate", "分类"],
  ["category", "分类"],
  ["categoryid", "分类 ID"],
  ["caty", "分类"],
  ["channel", "频道"],
  ["channelid", "频道 ID"],
  ["cid", "频道 ID"],
  ["city", "城市"],
  ["citycode", "城市代码"],
  ["classid", "分类 ID"],
  ["code", "代码"],
  ["colid", "栏目 ID"],
  ["column", "栏目"],
  ["columnid", "栏目 ID"],
  ["community", "社区"],
  ["configid", "配置 ID"],
  ["count", "返回数量"],
  ["country", "国家或地区"],
  ["creator", "创作者"],
  ["date", "日期"],
  ["datesort", "日期排序"],
  ["day", "日期"],
  ["department", "部门"],
  ["detail", "详情类型"],
  ["domain", "域名"],
  ["embed", "正文嵌入方式"],
  ["edition", "版本"],
  ["endpoint", "接口地址"],
  ["feed", "订阅源"],
  ["feeds", "订阅源"],
  ["fid", "栏目 ID"],
  ["filter", "筛选条件"],
  ["filters", "筛选条件"],
  ["format", "格式"],
  ["folder", "文件夹"],
  ["fulltext", "是否获取全文"],
  ["game", "游戏"],
  ["gender", "性别"],
  ["gid", "分组 ID"],
  ["gids", "分组 ID"],
  ["group", "分组"],
  ["handle", "账号名"],
  ["hashtag", "话题标签"],
  ["hexid", "十六进制 ID"],
  ["id", "内容 ID"],
  ["image", "图片"],
  ["img", "图片"],
  ["industry", "行业"],
  ["infotype", "资讯类型"],
  ["innersharedcontent", "是否包含分享内容"],
  ["journal", "期刊"],
  ["key", "标识"],
  ["keyword", "关键词"],
  ["keywords", "关键词"],
  ["kw", "关键词"],
  ["label", "标签"],
  ["labels", "标签"],
  ["lang", "语言"],
  ["language", "语言"],
  ["lid", "列表 ID"],
  ["limit", "返回数量"],
  ["limits", "返回数量"],
  ["listid", "列表 ID"],
  ["locale", "地区语言"],
  ["location", "地区"],
  ["login", "登录名"],
  ["loginuid", "用户 ID"],
  ["mediatype", "媒体类型"],
  ["mode", "模式"],
  ["name", "名称"],
  ["nav", "导航栏目"],
  ["number", "编号"],
  ["only_media", "仅媒体内容"],
  ["onlymedia", "仅媒体内容"],
  ["option", "选项"],
  ["order", "排序方式"],
  ["owner", "仓库所有者"],
  ["page", "页码"],
  ["parameters", "附加参数"],
  ["params", "附加参数"],
  ["path", "页面路径"],
  ["period", "时间范围"],
  ["platform", "平台"],
  ["playlist", "播放列表"],
  ["pphid", "澎湃号 ID"],
  ["province", "省份"],
  ["q", "关键词"],
  ["query", "搜索条件"],
  ["range", "范围"],
  ["rating", "评分"],
  ["region", "地区"],
  ["repo", "仓库名"],
  ["reposlug", "仓库名"],
  ["rid", "榜单 ID"],
  ["routeparams", "附加路由参数"],
  ["score", "分数"],
  ["section", "栏目"],
  ["server", "服务器"],
  ["sid", "栏目 ID"],
  ["site", "站点"],
  ["slug", "页面标识"],
  ["sort", "排序方式"],
  ["sortby", "排序字段"],
  ["sorttype", "排序方式"],
  ["source", "来源"],
  ["state", "状态"],
  ["status", "状态"],
  ["sub", "子分类"],
  ["subcategory", "子分类"],
  ["subsection", "子栏目"],
  ["tab", "栏目"],
  ["tag", "标签"],
  ["tagid", "标签 ID"],
  ["tags", "标签"],
  ["team", "团队"],
  ["tid", "分类 ID"],
  ["time", "时间"],
  ["timerange", "时间范围"],
  ["topic", "话题"],
  ["topicid", "话题 ID"],
  ["type", "类型"],
  ["typeid", "类型 ID"],
  ["types", "类型"],
  ["uid", "用户 ID"],
  ["url", "页面地址"],
  ["user", "用户名"],
  ["user_id", "用户 ID"],
  ["userid", "用户 ID"],
  ["username", "用户名"],
  ["version", "版本"],
  ["wildcard", "页面路径"],
  ["workspace", "工作区"],
  ["year", "年份"],
  ["abbr", "项目缩写"],
  ["acct", "联邦账号"],
  ["addlinkforpics", "图片链接"],
  ["advance", "高级搜索参数"],
  ["after", "向后天数"],
  ["alias", "别名"],
  ["all", "是否获取全部"],
  ["anon", "是否显示匿名用户"],
  ["appslug", "应用标识"],
  ["arch", "系统架构"],
  ["area", "地区"],
  ["articletype", "文章类型"],
  ["artifact", "构件 ID"],
  ["atype", "内容分类"],
  ["authornamebold", "作者名加粗"],
  ["bank", "银行"],
  ["before", "向前天数"],
  ["bittorrent", "是否包含种子链接"],
  ["book", "知识库 ID"],
  ["bookname", "图书名称"],
  ["brand", "品牌"],
  ["bsn", "板块 ID"],
  ["bureau", "司局"],
  ["cast", "演职人员"],
  ["catagory", "分类"],
  ["categories", "分类列表"],
  ["categorykey", "分类代码"],
  ["cattype", "分类筛选"],
  ["cddm", "菜单代码"],
  ["cdn", "CDN 节点"],
  ["channelnum", "栏目编号"],
  ["chaptercnt", "章节数量"],
  ["chart", "榜单类型"],
  ["cids", "分区 ID"],
  ["cited", "引用状态"],
  ["college", "学校"],
  ["coltype", "栏目类型"],
  ["communityurl", "社区地址"],
  ["company", "公司或单位"],
  ["compat", "兼容模式"],
  ["conference", "会议"],
  ["countries", "国家或地区"],
  ["countyname", "区县"],
  ["coveronly", "仅获取封面"],
  ["creators", "创作者标识"],
  ["cycle", "发布周期"],
  ["days", "最近天数"],
  ["device", "设备 ID"],
  ["difficultylimit", "难度范围"],
  ["digest", "摘要模式"],
  ["distributiongroup", "分发组"],
  ["district", "地区"],
  ["do", "操作类型"],
  ["downlinktype", "下载链接类型"],
  ["earlyaccess", "包含抢先体验内容"],
  ["email", "邮箱"],
  ["embedthumb", "嵌入封面"],
  ["encoding", "字符编码"],
  ["entityname", "实体名称"],
  ["eventtype", "事件类型"],
  ["excludesticky", "排除置顶内容"],
  ["explevels", "经验等级"],
  ["favcat", "收藏夹编号"],
  ["feature", "内容类型"],
  ["featured", "仅精选内容"],
  ["field", "研究领域"],
  ["filepath", "文件路径"],
  ["filterlanguage", "筛选语言"],
  ["filtershorts", "过滤短视频"],
  ["forcewebapi", "强制使用 Web API"],
  ["free", "免费内容"],
  ["freeonly", "仅免费内容"],
  ["from", "出发站"],
  ["fullcontent", "获取全文"],
  ["functionalflag", "视频嵌入方式"],
  ["gameversions", "游戏版本"],
  ["gchannel", "频道"],
  ["genre", "内容类型"],
  ["getall", "获取全部收藏"],
  ["getdescription", "获取全文"],
  ["gname", "分组名称"],
  ["grade", "年级"],
  ["grouping", "分组方式"],
  ["grpno", "艺人 ID"],
  ["grpno2", "商品分类 ID"],
  ["heightofpics", "图片高度"],
  ["hour", "时间跨度"],
  ["hub", "内容分区"],
  ["identifier", "用户标识"],
  ["ids", "筛选 ID"],
  ["iframe", "使用官方播放器"],
  ["important", "仅重要内容"],
  ["info", "隐藏节目信息"],
  ["interest", "兴趣分类"],
  ["item", "条目选择器"],
  ["itemcontent", "正文选择器"],
  ["itemdesc", "摘要选择器"],
  ["itemdescattr", "摘要属性"],
  ["itemlink", "链接选择器"],
  ["itemlinkattr", "链接属性"],
  ["itemlinkprefix", "链接前缀"],
  ["itempubdate", "发布时间选择器"],
  ["itempubdateattr", "发布时间属性"],
  ["itemtitle", "标题选择器"],
  ["itemtitleattr", "标题属性"],
  ["javatype", "Java 运行时类型"],
  ["jobtypes", "职位类型"],
  ["journals", "期刊来源 ID"],
  ["jrn", "期刊 ID"],
  ["json", "JSON 请求体"],
  ["k", "统计天数"],
  ["keykind", "文章分类"],
  ["kind", "平台类型"],
  ["languagetag", "语言标签"],
  ["latest", "仅最近一周"],
  ["latestadditions", "包含新增内容"],
  ["latestalerts", "包含提醒"],
  ["latestedits", "包含变更"],
  ["latestpictures", "包含图片"],
  ["level", "等级"],
  ["link", "链接"],
  ["linktype", "链接类型"],
  ["listtype", "榜单类型"],
  ["loaders", "加载器"],
  ["magazine", "刊物"],
  ["maincat", "主分类 ID"],
  ["major", "专业 ID"],
  ["maker", "厂商"],
  ["market", "市场代码"],
  ["maxprice", "最高价格"],
  ["maxreplies", "最多回复数"],
  ["media", "媒体类型"],
  ["medianumber", "媒体编号"],
  ["ministry", "部门"],
  ["minprice", "最低价格"],
  ["minrating", "最低评分"],
  ["minreplies", "最少回复数"],
  ["modeintitle", "标题中显示模式"],
  ["model", "产品型号"],
  ["mpname", "公众号名称"],
  ["ncode", "小说代码"],
  ["network", "网络"],
  ["newstype", "资讯类型"],
  ["nmaxinappropriatescore", "不适宜内容分数上限"],
  ["node", "栏目 ID"],
  ["num", "细分类别"],
  ["office", "办事机构"],
  ["option1", "主筛选项"],
  ["option2", "次筛选项"],
  ["options", "附加选项"],
  ["orderby", "排序字段"],
  ["orderdirection", "排序方向"],
  ["org", "组织名称"],
  ["origin", "工程版本"],
  ["original", "返回原始数据"],
  ["os", "操作系统"],
  ["p", "页码"],
  ["pagelimit", "最大抓取页数"],
  ["pagesize", "分页数量"],
  ["pattern", "匹配规则"],
  ["pcodejiguan", "文种分类"],
  ["phone", "手机号后四位"],
  ["pkg", "软件包名"],
  ["pname", "产品名称"],
  ["pollution", "污染指标"],
  ["preview", "图片预览"],
  ["product", "内容分类"],
  ["products", "产品名称"],
  ["producttype", "产品类型"],
  ["program", "节目分类"],
  ["projecttag", "项目标签"],
  ["proma", "栏目 ID"],
  ["ptype", "类型"],
  ["pub", "出版方 ID"],
  ["punumber", "公开号"],
  ["pushed", "推送排序"],
  ["qs", "查询参数"],
  ["quality", "质量"],
  ["qw", "关键词"],
  ["radius", "搜索半径"],
  ["ranktype", "榜单类型"],
  ["rated", "评级范围"],
  ["readable", "易读排版"],
  ["recommend", "仅精华主题"],
  ["recommendlevel", "推荐等级"],
  ["recruittype", "招聘类型"],
  ["redirect1", "兼容参数一"],
  ["redirect2", "兼容参数二"],
  ["report", "报告 ID"],
  ["reporter", "作者 UUID"],
  ["reqcode", "包裹编号"],
  ["revealspoilers", "显示剧透图片"],
  ["route", "站点地图路径"],
  ["sc", "分类"],
  ["school", "学校 ID"],
  ["scope", "栏目分类"],
  ["script", "脚本 ID"],
  ["search", "主题筛选"],
  ["searchcatcode", "分类名称"],
  ["searchparams", "搜索参数"],
  ["searchquerytype", "搜索类型"],
  ["seasonnumber", "季数"],
  ["sec", "侧边栏 ID"],
  ["securitykey", "安全密钥"],
  ["select", "函件类别"],
  ["selname", "产品序列号"],
  ["series", "系列标识"],
  ["seriesname", "系列名称"],
  ["service", "服务类型"],
  ["sheet", "表单"],
  ["shippingcarrier", "承运商"],
  ["since", "时间范围"],
  ["size", "返回数量"],
  ["sizeofauthoravatar", "作者头像尺寸"],
  ["sizeofquotedauthoravatar", "引用作者头像尺寸"],
  ["sn", "动画编号"],
  ["sortingfield", "排序字段"],
  ["sortreverse", "倒序方式"],
  ["space", "空间 ID"],
  ["spokenlanguage", "口语语言"],
  ["sport", "体育项目"],
  ["squads", "队伍"],
  ["staffpicks", "仅编辑精选"],
  ["stage", "阶段"],
  ["store", "商店"],
  ["story", "故事类型"],
  ["studio", "工作室"],
  ["subcate", "子分类"],
  ["subchannel", "子频道"],
  ["subcolumn", "子栏目"],
  ["subject", "学科"],
  ["subjecttype", "内容类型"],
  ["subpath", "子路径"],
  ["subsite", "子站点"],
  ["subtitle", "仅含字幕"],
  ["subtype", "子分类"],
  ["suburl", "下级目录"],
  ["suffix", "路径后缀"],
  ["symbol", "股票代码"],
  ["tagslug", "标签标识"],
  ["tagstrategy", "标签匹配方式"],
  ["target", "计价货币"],
  ["term", "文章类型"],
  ["thread", "主题标识"],
  ["ticker", "股票代码"],
  ["timeframe", "时间范围"],
  ["timeperiod", "时间范围"],
  ["timewindow", "时间范围"],
  ["title", "订阅标题"],
  ["titleonly", "仅标题"],
  ["to", "到达站"],
  ["token", "访问令牌"],
  ["topicpath", "话题路径"],
  ["trackingnumber", "物流单号"],
  ["type1", "一级分类代码"],
  ["type2", "二级分类代码"],
  ["updatedafter", "更新起始日期"],
  ["urlpath", "页面路径"],
  ["usertype", "作者 ID"],
  ["val", "产品标识"],
  ["value", "筛选值"],
  ["variant", "语言变体"],
  ["ver", "版本"],
  ["versiontype", "游戏版本类型"],
  ["votefliter", "投票数筛选"],
  ["wd", "关键词"],
  ["what", "内容类型"],
  ["widthofpics", "图片宽度"],
  ["wildcard2", "附加页面路径"],
  ["word", "关键词"],
  ["xpt", "搜狐号 ID"],
]);

const CATEGORY_MAP = new Map([
  ["ai", "ai"],
  ["anime", "anime"],
  ["blog", "blog"],
  ["business", "business"],
  ["comic", "comic"],
  ["design", "design"],
  ["education", "education"],
  ["finance", "finance"],
  ["food", "food"],
  ["game", "game"],
  ["government", "public"],
  ["health", "health"],
  ["journal", "reading"],
  ["life", "home"],
  ["multimedia", "video"],
  ["new-media", "social"],
  ["picture", "photo"],
  ["popular", "general"],
  ["programming", "programming"],
  ["reading", "reading"],
  ["science", "science"],
  ["social-media", "social"],
  ["study", "education"],
  ["traditional-media", "news"],
  ["travel", "travel"],
  ["university", "education"],
]);

function text(value) {
  return String(value ?? "").trim();
}

function boundedText(value, maxLength) {
  return [...text(value)].slice(0, maxLength).join("");
}

function list(value) {
  return Array.isArray(value) ? value : [];
}

function sha256(value) {
  return crypto.createHash("sha256").update(String(value), "utf8").digest("hex");
}

function stableIds(keys, base) {
  const used = new Set();
  const result = new Map();
  for (const key of [...keys].sort((left, right) => left.localeCompare(right))) {
    let offset = BigInt(`0x${sha256(key).slice(0, 15)}`) % ID_RANGE;
    let candidate = String(base + offset);
    while (used.has(candidate)) {
      offset = (offset + 1n) % ID_RANGE;
      candidate = String(base + offset);
    }
    used.add(candidate);
    result.set(key, candidate);
  }
  return result;
}

function sqlText(value) {
  if (value === null || value === undefined || value === "") return "NULL";
  const normalized = String(value)
    .replace(/\r\n?/gu, "\n")
    .split("\n")
    .map((line) => line.replace(/[ \t]+$/gu, ""))
    .join("\n");
  return `'${normalized.replaceAll("'", "''")}'`;
}

function sqlJson(value) {
  return `${sqlText(JSON.stringify(value))}::jsonb`;
}

function bool(value) {
  return value ? "true" : "false";
}

function normalizedKey(value) {
  return text(value).replace(/[^A-Za-z0-9]/g, "").toLowerCase();
}

function slug(value) {
  return text(value)
    .normalize("NFKD")
    .replace(/[^\p{Letter}\p{Number}]+/gu, "-")
    .replace(/^-+|-+$/gu, "")
    .toLowerCase();
}

function asciiSlug(value) {
  return text(value)
    .normalize("NFKD")
    .replace(/[^\x00-\x7F]/gu, "")
    .replace(/[^A-Za-z0-9]+/gu, "-")
    .replace(/^-+|-+$/gu, "")
    .toLowerCase();
}

function canonicalHttpUrl(value) {
  const source = text(value);
  if (!/^https?:\/\//iu.test(source)) return source;
  try {
    const url = new URL(source);
    url.hash = "";
    url.hostname = url.hostname.toLowerCase();
    url.protocol = url.protocol.toLowerCase();
    if (url.searchParams.has("code") && url.searchParams.size === 1) {
      url.search = "";
    }
    const rendered = url.toString();
    return url.pathname === "/" && !url.search
      ? rendered.replace(/\/$/u, "")
      : rendered.replace(/\/$/u, "");
  } catch {
    return source.replace(/\/$/u, "");
  }
}

function rootHttpUrl(value) {
  const source = homeUrl(value);
  if (!source) return "";
  const url = new URL(source);
  return `${url.protocol}//${url.host}/`;
}

function normalizedHost(value) {
  const source = homeUrl(value);
  return source ? new URL(source).hostname.toLowerCase().replace(/\.$/u, "") : "";
}

function isInfrastructureHost(value) {
  const host = normalizedHost(value);
  return Boolean(host) && (
    /(?:^|\.)(?:feedburner\.com|simplecast\.com|art19\.com|anyfeeder\.com|wechat2rss\.xlab\.app)$/iu
      .test(host)
    || host.includes("rsshub")
  );
}

function uniqueMapValue(map, key) {
  if (!key) return "";
  const values = map.get(key);
  return values?.size === 1 ? [...values][0] : "";
}

function addIdentityLookup(map, key, platformKey) {
  if (!key || !platformKey) return;
  if (!map.has(key)) map.set(key, new Set());
  map.get(key).add(platformKey);
}

function buildPlatformIdentityIndex(baseInventory, rsshubCatalog) {
  const byUrl = new Map();
  const byHost = new Map();
  const byName = new Map();
  const platforms = [
    ...list(baseInventory.platforms).map((platform) => ({
      platformKey: text(platform.platformKey),
      platformName: text(platform.platformName),
      homeUrl: text(platform.homeUrl),
      sourceUrls: list(platform.sourceUrls),
    })),
    ...rsshubCatalog.platforms.map((platform) => ({
      platformKey: text(platform.key),
      platformName: text(platform.name),
      homeUrl: text(platform.homeUrl),
      sourceUrls: [text(platform.homeUrl)],
    })),
    ...ADDITIONAL_PLATFORM_IDENTITIES,
  ];
  for (const platform of platforms) {
    addIdentityLookup(byName, text(platform.platformName).toLocaleLowerCase(), platform.platformKey);
    for (const sourceUrl of [platform.homeUrl, ...list(platform.sourceUrls)]) {
      addIdentityLookup(byUrl, canonicalHttpUrl(sourceUrl), platform.platformKey);
      if (!isInfrastructureHost(sourceUrl)) {
        addIdentityLookup(byHost, normalizedHost(sourceUrl), platform.platformKey);
      }
    }
  }
  return { byUrl, byHost, byName };
}

function directPlatformHomeUrl(entry, platformKey, identityIndex) {
  const overridden = rootHttpUrl(FOLO_DIRECT_PLATFORM_HOME_OVERRIDES.get(entry.title));
  if (overridden) return overridden;
  for (const candidate of [entry.siteUrl, entry.url]) {
    if (!candidate || isInfrastructureHost(candidate)) continue;
    const candidateHost = normalizedHost(candidate);
    const matchedKey = uniqueMapValue(identityIndex.byHost, candidateHost);
    if (!matchedKey || matchedKey === platformKey) {
      return rootHttpUrl(candidate);
    }
  }
  return "";
}

function escapeRegex(value) {
  return value.replace(/[.*+?^${}()|[\]\\]/gu, "\\$&");
}

function parameterTitle(key, context = "") {
  const normalized = normalizedKey(key);
  if ((normalized.startsWith("wildcard") || normalized === "product")
      && /microsoft.*mcr\/product|mcr\/product/iu.test(text(context))) {
    return "产品路径";
  }
  const configured = PARAMETER_LABELS.get(normalized);
  if (configured) return configured;
  if (normalized.endsWith("id")) return "目标 ID";
  if (normalized.startsWith("is")
      || normalized.startsWith("has")
      || normalized.startsWith("include")
      || normalized.startsWith("need")
      || normalized.startsWith("show")
      || normalized.startsWith("disable")) {
    return "功能开关";
  }
  return "订阅参数";
}

function contextualParameterTitle(key, description, context = "") {
  const normalized = normalizedKey(key);
  const source = plainDescription(description);
  if (normalized === "kolid") return "KOL 标识";
  if (normalized === "gistid") return "Gist 内容 ID";
  if (normalized === "section" && /版块|栏目/iu.test(source)) return "栏目";
  if (normalized.startsWith("wildcard")
      && /repository path|mcr\.microsoft\.com|产品仓库路径/iu.test(source)) {
    return "产品路径";
  }
  const semanticTitle = semanticParameterTitle({ key, description: source, context });
  if (semanticTitle) return semanticTitle;
  if (normalized === "product") {
    if (/repository path|mcr\.microsoft\.com|仓库路径/iu.test(source)) {
      return "产品路径";
    }
    if (/公告分类|分类/iu.test(source)) {
      return "公告分类";
    }
  }
  if (!["id", "aid"].includes(normalized)) {
    return parameterTitle(key, context);
  }
  const contexts = [
    ["公众号", "公众号 ID"],
    ["用户", "用户 ID"],
    ["账号", "账号 ID"],
    ["频道", "频道 ID"],
    ["栏目", "栏目 ID"],
    ["分类", "分类 ID"],
    ["话题", "话题 ID"],
    ["视频", "视频 ID"],
    ["文章", "文章 ID"],
    ["图书", "图书 ID"],
  ];
  return contexts.find(([keyword]) => source.includes(keyword))?.[1] || parameterTitle(key, context);
}

function routeParameters(route) {
  const parameters = [];
  const pattern = /:([A-Za-z0-9_]+)(?:\{([^}]*)\})?(\?)?/gu;
  for (const match of normalizedRouteTemplate(route).matchAll(pattern)) {
    parameters.push({
      catchAll: Boolean(match[2]),
      key: match[1],
      optional: Boolean(match[3]),
    });
  }
  return parameters;
}

function normalizedRouteTemplate(route) {
  let wildcardIndex = 0;
  let patternDepth = 0;
  let normalized = "";
  for (const character of text(route)) {
    if (character === "{") {
      patternDepth += 1;
      normalized += character;
      continue;
    }
    if (character === "}") {
      patternDepth = Math.max(0, patternDepth - 1);
      normalized += character;
      continue;
    }
    if (character !== "*" || patternDepth > 0) {
      normalized += character;
      continue;
    }
    wildcardIndex += 1;
    const suffix = wildcardIndex === 1 ? "" : String(wildcardIndex);
    if (!normalized.endsWith("/")) normalized += "/";
    normalized += `:wildcard${suffix}{.+}?`;
  }
  normalized = normalized.replace(/\/{2,}/gu, "/");
  return normalized.length > 1 ? normalized.replace(/\/+$/u, "") : normalized;
}

function normalizedMarkdownParameterKey(value) {
  return text(value)
    .replaceAll("\\_", "_")
    .replace(/[`*]/gu, "")
    .trim();
}

function parseMarkdownTables(value) {
  const lines = text(value).split(/\r?\n/gu);
  const tables = [];
  let index = 0;
  while (index + 1 < lines.length) {
    const header = lines[index].trim();
    const separator = lines[index + 1].trim();
    if (!header.startsWith("|")
        || !separator.startsWith("|")
        || !/\|\s*:?-{3,}/u.test(separator)) {
      index += 1;
      continue;
    }
    const headers = header.slice(1, -1).split("|").map((cell) => cell.trim());
    const rows = [];
    index += 2;
    while (index < lines.length && lines[index].trim().startsWith("|")) {
      const source = lines[index].trim().replace(/^\||\|$/gu, "");
      const cells = source.split("|").map((cell) => cell.trim());
      if (cells.length >= headers.length) {
        rows.push(cells.slice(0, headers.length));
      }
      index += 1;
    }
    tables.push({ headers, rows });
  }
  return tables;
}

function markdownRouteParameters(value) {
  const result = [];
  for (const table of parseMarkdownTables(value)) {
    const normalizedHeaders = table.headers.map(normalizedKey);
    const keyIndex = normalizedHeaders.findIndex((header) => (
      ["key", "name", "parameter", "parameters", "参数", "参数名"].includes(header)
    ));
    if (keyIndex < 0) continue;
    const descriptionIndex = normalizedHeaders.findIndex((header) => (
      ["description", "meaning", "说明", "描述"].includes(header)
    ));
    const acceptsIndex = normalizedHeaders.findIndex((header) => (
      [
        "accepts",
        "acceptedvalues",
        "option",
        "options",
        "value",
        "values",
        "type",
        "接受值",
        "可选值",
      ].includes(header)
    ));
    const defaultIndex = normalizedHeaders.findIndex((header) => (
      ["default", "defaultsto", "defaults", "默认值"].includes(header)
    ));
    for (const cells of table.rows) {
      const key = normalizedMarkdownParameterKey(cells[keyIndex]);
      if (!/^[A-Za-z][A-Za-z0-9_[\].-]*$/u.test(key)) continue;
      result.push({
        key,
        description: descriptionIndex < 0 ? "" : plainDescription(cells[descriptionIndex]),
        accepts: acceptsIndex < 0 ? "" : plainDescription(cells[acceptsIndex]),
        defaultValue: defaultIndex < 0 ? "" : plainDescription(cells[defaultIndex]),
      });
    }
  }
  return result;
}

function routeParameterDefinitions(route, metadata, namespace) {
  const declaredRouteParameters = routeParameters(route);
  if (!declaredRouteParameters.some((parameter) => parameter.key === "routeParams")) return [];
  const pathParameterKeys = new Set(
    declaredRouteParameters.map((parameter) => normalizedKey(parameter.key)),
  );
  const merged = new Map();
  for (const item of [
    ...markdownRouteParameters(metadata.description),
    ...markdownRouteParameters(namespace.description),
  ]) {
    if (pathParameterKeys.has(normalizedKey(item.key))) continue;
    if (!merged.has(item.key)) merged.set(item.key, item);
  }
  return [...merged.values()].slice(0, 31);
}

function simpleOptions(value) {
  const source = text(value)
    .replaceAll("`", "")
    .replace(/\bor\b/giu, "/")
    .replace(/\s+/gu, " ");
  if (!source || /string|integer|number|unspecified/iu.test(source)) return [];
  const values = [...new Set(
    source.split(/[\/|、,]/gu)
      .map((item) => item.trim())
      .filter((item) => /^[A-Za-z0-9_.-]{1,32}$/u.test(item)),
  )];
  return values.length > 1 && values.length <= 12
    ? values.map((item) => ({ label: item, value: item }))
    : [];
}

function parameterLocationHint(key, description, platformName, preciseTitle = true) {
  const normalized = normalizedKey(key);
  const source = plainDescription(description).toLowerCase();
  const platform = text(platformName) || "平台";
  const title = preciseTitle
    ? contextualParameterTitle(key, description, platformName)
    : parameterTitle(key);
  if (normalized.startsWith("wildcard")) {
    return `打开${platform}的目标页面并设置所需筛选条件，复制平台域名后的完整路径或筛选参数片段。`;
  }
  if (normalized === "configid") {
    return "该值对应 RSSHub 服务端预先配置的 Discourse 配置 ID，由部署管理员提供。";
  }
  if (normalized === "fulltext") {
    return "填写 1 表示获取通知指向帖子的全文，留空表示关闭全文获取。";
  }
  if (normalized === "favcat") {
    return "打开 E-Hentai 收藏页面，从地址栏的 favcat 参数中复制收藏夹编号。";
  }
  if (normalized === "params" && source.includes("e-hentai")) {
    return "打开 E-Hentai 搜索结果页，复制地址栏问号后面的完整搜索参数。";
  }
  if (normalized === "email") {
    return "填写已在 RSSHub 服务端 IMAP 配置中授权的邮箱地址。";
  }
  if (normalized === "folder") {
    return "填写邮箱文件夹名称，例如 INBOX；不确定时使用默认收件箱。";
  }
  if (normalized === "product" && /repository path|mcr\.microsoft\.com|仓库路径/iu.test(source)) {
    return "填写 mcr.microsoft.com 域名后的产品仓库路径，例如 dotnet/framework/runtime。";
  }
  if (normalized === "product" && /公告分类|分类/iu.test(source)) {
    return "按路由说明填写公告分类代码，例如 live、vc 或 wh。";
  }
  if (normalized === "pphid") {
    return "打开目标澎湃号主页，从浏览器地址栏中复制澎湃号 ID。";
  }
  if (["uid", "userid", "loginuid"].includes(normalized)) {
    return `打开${platform}的目标账号主页，从浏览器地址栏中复制用户 ID。`;
  }
  if (["account", "author", "creator", "handle", "login", "user", "username"].includes(normalized)) {
    return `打开${platform}的目标账号主页，从地址栏或主页资料中复制账号名。`;
  }
  if (["channel", "channelid", "cid", "column", "fid", "section"].includes(normalized)) {
    return `打开${platform}的目标频道或栏目页，从地址栏中复制频道或栏目标识。`;
  }
  if (["owner", "repo", "reposlug", "branch"].includes(normalized)) {
    return "打开目标代码仓库，从仓库地址中复制对应的所有者、仓库名或分支。";
  }
  if (["cat", "cate", "category", "categoryid", "caty", "tab", "tid", "type"].includes(normalized)) {
    return `打开${platform}对应的分类或榜单页面，从地址栏或页面分类入口中找到该值。`;
  }
  if (["keyword", "keywords", "kw", "q", "query"].includes(normalized)) {
    return "直接填写希望持续订阅的搜索词，不需要从页面地址中复制。";
  }
  if (["lang", "language", "locale"].includes(normalized)) {
    return "选择或填写语言代码，例如 zh-CN、en；不确定时使用默认值。";
  }
  if (/^(是否|仅|包含|获取|使用|过滤|排除|显示|隐藏|返回原始)/u.test(title)) {
    return `按渠道说明选择是否开启“${title}”；不确定时使用默认值。`;
  }
  if (/(数量|页数|天数|回复数|评分|半径|高度|宽度|尺寸|分数上限)$/u.test(title)) {
    return `按订阅范围填写${title}；不确定时使用默认值。`;
  }
  if (/(时间|日期|周期|年份|季数)$/u.test(title)) {
    return `按渠道说明填写${title}，格式以输入示例或可选值为准。`;
  }
  if (/(令牌|密钥)$/u.test(title)) {
    return `按渠道说明从${platform}的账号页面或开发者设置中取得${title}，不要填写其他账号的凭据。`;
  }
  if (["url", "domain", "path", "site", "slug"].includes(normalized)) {
    return `打开${platform}的目标页面，从浏览器地址栏中复制对应地址或路径。`;
  }
  if (source.includes("url") || source.includes("address") || source.includes("地址")) {
    return `打开${platform}的目标页面，按说明从浏览器地址栏提取该参数。`;
  }
  return `打开${platform}对应的账号、栏目或内容页面，从地址栏、筛选项或页面资料中查找${title}。`;
}

function parameterUserHint(
  key,
  description,
  defaultValue,
  options,
  example,
  optional,
  platformName,
  preciseTitle = true,
) {
  const parts = [parameterLocationHint(key, description, platformName, preciseTitle)];
  if (example) parts.push(`示例：${example}。`);
  if (options.length) {
    parts.push(`可选值：${options.map((option) => (
      option.label === option.value
        ? option.value
        : `${option.label}=${option.value}`
    )).join("、")}。`);
  }
  if (defaultValue && !/^(none|unspecified)$/iu.test(defaultValue)) {
    parts.push(`默认值：${defaultValue}。`);
  }
  if (optional) parts.push("该参数可选，不确定时可留空。");
  return parts.join("");
}

function exampleParameters(route, example) {
  const values = {};
  const routeSegments = normalizedRouteTemplate(route).split("/").filter(Boolean);
  const exampleSegments = text(example).split("/").filter(Boolean);
  let exampleIndex = 0;
  for (let index = 0; index < routeSegments.length; index += 1) {
    const segment = routeSegments[index];
    const match = segment.match(/^:([A-Za-z0-9_]+)(?:\{([^}]*)\})?(\?)?$/u);
    if (!match) {
      if (exampleSegments[exampleIndex] === segment) exampleIndex += 1;
      continue;
    }
    const [, key, catchAll] = match;
    if (catchAll) {
      values[key] = decodeValue(exampleSegments.slice(exampleIndex).join("/"));
      break;
    }
    if (exampleIndex < exampleSegments.length) {
      values[key] = decodeValue(exampleSegments[exampleIndex]);
      exampleIndex += 1;
    }
  }
  return values;
}

function decodeValue(value) {
  try {
    return decodeURIComponent(value);
  } catch {
    return value;
  }
}

function parameterMetadata(value) {
  if (typeof value === "string") {
    return { defaultValue: "", description: value, options: [] };
  }
  if (!value || typeof value !== "object") {
    return { defaultValue: "", description: "", options: [] };
  }
  return {
    defaultValue: text(value.default),
    description: text(value.description),
    options: list(value.options).map((option) => {
      if (typeof option === "string") return { label: option, value: option };
      return {
        label: text(option?.label || option?.value),
        value: text(option?.value),
      };
    }).filter((option) => option.value),
  };
}

function explicitQueryParameter(value) {
  return /\bquery\s+param(?:eter)?\b/iu.test(
    plainDescription(parameterMetadata(value).description),
  );
}

function routeParameterMetadataBindings(parameters, metadata) {
  const definitions = metadata?.parameters && typeof metadata.parameters === "object"
    ? metadata.parameters
    : {};
  const entries = Object.entries(definitions);
  const bindings = new Map();
  const usedKeys = new Set();

  for (const parameter of parameters) {
    if (!Object.hasOwn(definitions, parameter.key)) continue;
    bindings.set(parameter.key, {
      sourceKey: parameter.key,
      value: definitions[parameter.key],
    });
    usedKeys.add(parameter.key);
  }

  for (const parameter of parameters) {
    if (bindings.has(parameter.key)) continue;
    const normalized = normalizedKey(parameter.key);
    const matches = entries.filter(([key]) => (
      !usedKeys.has(key) && normalizedKey(key) === normalized
    ));
    if (matches.length !== 1) continue;
    const [sourceKey, value] = matches[0];
    bindings.set(parameter.key, { sourceKey, value });
    usedKeys.add(sourceKey);
  }

  const unresolved = parameters.filter((parameter) => !bindings.has(parameter.key));
  const unusedEntries = entries.filter(([key]) => !usedKeys.has(key));
  if (unresolved.length === 1
      && unusedEntries.length === 1
      && !explicitQueryParameter(unusedEntries[0][1])) {
    const [sourceKey, value] = unusedEntries[0];
    bindings.set(unresolved[0].key, { sourceKey, value });
  }
  return bindings;
}

function helpLinks(description) {
  const links = [];
  const seen = new Set();
  const markdownPattern = /\[([^\]]+)\]\((https?:\/\/[^)\s]+)\)/gu;
  for (const match of text(description).matchAll(markdownPattern)) {
    if (seen.has(match[2])) continue;
    seen.add(match[2]);
    links.push({ label: match[1], url: match[2] });
  }
  const rawPattern = /https?:\/\/[^\s)`\]]+/gu;
  for (const match of text(description).matchAll(rawPattern)) {
    if (seen.has(match[0])) continue;
    seen.add(match[0]);
    links.push({ label: new URL(match[0]).hostname, url: match[0] });
  }
  return links;
}

function plainDescription(value) {
  return text(value)
    .replace(/\[([^\]]+)\]\((https?:\/\/[^)\s]+)\)/gu, "$1")
    .replace(/`([^`]+)`/gu, "$1")
    .replace(/\s+/gu, " ");
}

function templateSchema(route, metadata, namespace, requirements) {
  const parameters = routeParameters(route);
  const templateRequiresInput = parameters.some((parameter) => !parameter.optional);
  const examples = exampleParameters(route, metadata.example);
  const properties = {};
  const required = [];
  const metadataBindings = routeParameterMetadataBindings(parameters, metadata);
  const expandedRouteParameters = routeParameterDefinitions(route, metadata, namespace);
  const routeParameterKeys = [];
  let routeParameterRequired = false;
  for (const parameter of parameters) {
    if (parameter.key === "routeParams" && expandedRouteParameters.length) {
      routeParameterRequired = !parameter.optional;
      for (const expanded of expandedRouteParameters) {
        const options = simpleOptions(expanded.accepts);
        const defaultValue = /^(none|unspecified)$/iu.test(expanded.defaultValue)
          ? ""
          : expanded.defaultValue;
        const title = templateRequiresInput
          ? contextualParameterTitle(
            expanded.key,
            expanded.description,
            `${namespace.name} ${route}`,
          )
          : parameterTitle(expanded.key, `${namespace.name} ${route}`);
        routeParameterKeys.push(expanded.key);
        properties[expanded.key] = {
          type: "string",
          minLength: 0,
          title,
          description: parameterUserHint(
            expanded.key,
            expanded.description,
            defaultValue,
            options,
            "",
            true,
            namespace.name,
            templateRequiresInput,
          ),
          markdownDescription: expanded.description,
          sourceDescription: expanded.description,
          default: defaultValue,
          example: "",
          placeholder: `请输入${title}`,
          helpLinks: helpLinks(expanded.description),
          catchAll: false,
          options,
          transport: "routeParams",
        };
        if (templateRequiresInput && isSensitiveParameter({
          key: expanded.key,
          title,
          description: expanded.description,
        })) {
          properties[expanded.key].sensitive = true;
        }
      }
      continue;
    }
    const binding = metadataBindings.get(parameter.key);
    const semanticKey = binding?.sourceKey || parameter.key;
    const configured = parameterMetadata(binding?.value);
    if (!parameter.optional) required.push(parameter.key);
    const description = configured.description
      || (parameter.catchAll
        ? "复制目标页面地址中平台域名后的完整路径或筛选参数片段。"
        : "填写该平台此项参数的值。通常可以从目标页面地址、账号主页或平台分类说明中找到。");
    const title = templateRequiresInput
      ? contextualParameterTitle(
        semanticKey,
        description,
        `${namespace.name} ${route}`,
      )
      : parameterTitle(semanticKey, `${namespace.name} ${route}`);
    const parameterHelpLinks = helpLinks(description);
    const example = examples[parameter.key] || configured.defaultValue;
    properties[parameter.key] = {
      type: "string",
      minLength: parameter.optional ? 0 : 1,
      title,
      description: parameterUserHint(
        semanticKey,
        description,
        configured.defaultValue,
        configured.options,
        example,
        parameter.optional,
        namespace.name,
        templateRequiresInput,
      ),
      markdownDescription: description,
      sourceDescription: plainDescription(description),
      default: configured.defaultValue,
      example,
      placeholder: example
        ? `例如：${example}`
        : `请输入${title}`,
      helpLinks: parameterHelpLinks,
      catchAll: parameter.catchAll,
      options: configured.options,
      transport: "path",
    };
    if (templateRequiresInput && isSensitiveParameter({ key: semanticKey, title, description })) {
      properties[parameter.key].sensitive = true;
    }
  }
  const schema = {
    type: "object",
    required,
    properties,
    routeParameterKeys,
    routeParameterRequired,
  };
  const requiredConfigKeys = requirements?.requiredConfigKeys || [];
  if (templateRequiresInput && requiredConfigKeys.length > 0) {
    schema.serverPrerequisites = {
      providerType: "rsshub",
      requiredConfigKeys,
      descriptions: requirements.configDescriptions || {},
      message: "该渠道除用户填写参数外，还需要部署管理员先配置 RSSHub 服务端凭据或账号信息。",
    };
  }
  return schema;
}

function runtimeRequirements(features, namespaceKey) {
  const configured = features?.requireConfig;
  const required = [];
  const optional = [];
  const descriptions = {};
  if (Array.isArray(configured)) {
    for (const item of configured) {
      if (typeof item === "string" && text(item)) {
        required.push(text(item));
      } else if (item && typeof item === "object" && text(item.name)) {
        const target = item.optional ? optional : required;
        target.push(text(item.name));
        if (text(item.description)) descriptions[text(item.name)] = text(item.description);
      }
    }
  } else if (typeof configured === "string" && text(configured)) {
    required.push(text(configured));
  } else if (configured === true) {
    required.push("PLATFORM_SPECIFIC_CONFIG");
  }
  const provider = providerConfigKeys(namespaceKey);
  required.push(...provider.required);
  optional.push(...provider.optional);
  const requiredConfigKeys = [...new Set(required)].sort();
  const optionalConfigKeys = [...new Set(optional)]
    .filter((key) => !requiredConfigKeys.includes(key))
    .sort();
  return {
    requireConfig: requiredConfigKeys.length > 0 || optionalConfigKeys.length > 0,
    requirePuppeteer: Boolean(features?.requirePuppeteer),
    antiCrawler: Boolean(features?.antiCrawler),
    requiredConfigKeys,
    optionalConfigKeys,
    configDescriptions: descriptions,
  };
}

function homeUrl(value) {
  const source = text(value).replace(/^\.+/u, "");
  if (!source) return "";
  try {
    return new URL(/^https?:\/\//iu.test(source) ? source : `https://${source}`).toString();
  } catch {
    return "";
  }
}

function sourceCategories(namespace, routes) {
  const keys = new Set();
  for (const category of list(namespace.categories)) {
    keys.add(CATEGORY_MAP.get(category) || "");
  }
  for (const route of routes) {
    for (const category of list(route.metadata.categories)) {
      keys.add(CATEGORY_MAP.get(category) || "");
    }
  }
  keys.delete("");
  if (keys.size === 0) keys.add("general");
  return [...keys].sort();
}

function platformType(categories) {
  const keys = new Set(categories);
  if (keys.has("social")) return "social";
  if (keys.has("blog")) return "blog";
  if (["public", "education", "science"].some((key) => keys.has(key))) return "organization";
  if (["news", "general", "video", "music", "photo", "comic", "anime", "game"]
    .some((key) => keys.has(key))) return "media";
  return "other";
}

function channelKey(namespace, route) {
  const readable = route
    .toLowerCase()
    .replace(/[^a-z0-9]+/gu, "-")
    .replace(/^-+|-+$/gu, "")
    .slice(0, 72);
  const suffix = sha256(`${namespace}:${route}`).slice(0, 12);
  const prefix = `rsshub-${namespace}-${readable || "route"}`;
  return `${prefix.slice(0, MAX_CHANNEL_KEY_LENGTH - suffix.length - 1)}-${suffix}`;
}

function foloInstanceChannelKey(entry) {
  const readable = asciiSlug(entry.title) || asciiSlug(entry.url) || "channel";
  const suffix = sha256(entry.url).slice(0, 12);
  const prefix = `folo-rsshub-${readable}`;
  return `${prefix.slice(0, MAX_CHANNEL_KEY_LENGTH - suffix.length - 1)}-${suffix}`;
}

function rsshubTopFeedChannelKey(entry) {
  const readable = asciiSlug(entry.title) || asciiSlug(entry.url) || "channel";
  const suffix = sha256(entry.url).slice(0, 12);
  const prefix = `rsshub-top-${readable}`;
  return `${prefix.slice(0, MAX_CHANNEL_KEY_LENGTH - suffix.length - 1)}-${suffix}`;
}

function foloDirectChannelKey(entry) {
  const readable = asciiSlug(entry.title) || asciiSlug(new URL(entry.url).hostname) || "feed";
  const suffix = sha256(entry.url).slice(0, 12);
  const prefix = `folo-feed-${readable}`;
  return `${prefix.slice(0, MAX_CHANNEL_KEY_LENGTH - suffix.length - 1)}-${suffix}`;
}

function routeMatcher(route) {
  const normalized = normalizedRouteTemplate(route);
  const parameterPattern = /:([A-Za-z0-9_]+)(?:\{([^}]*)\})?(\?)?/gu;
  let expression = "^";
  let staticSegments = 0;
  let requiredParameters = 0;
  let cursor = 0;
  for (const parameter of normalized.matchAll(parameterPattern)) {
    let literal = normalized.slice(cursor, parameter.index);
    const [, , catchAll, optional] = parameter;
    const valuePattern = catchAll ? ".+" : "[^/]+";
    if (optional && literal.endsWith("/")) {
      literal = literal.slice(0, -1);
      expression += escapeRegex(literal) + `(?:/${valuePattern})?`;
    } else {
      expression += escapeRegex(literal) + valuePattern;
    }
    staticSegments += literal.split("/").filter(Boolean).length;
    if (!optional) requiredParameters += 1;
    cursor = parameter.index + parameter[0].length;
  }
  const suffix = normalized.slice(cursor);
  expression += escapeRegex(suffix);
  staticSegments += suffix.split("/").filter(Boolean).length;
  expression += "/?$";
  return {
    regex: new RegExp(expression, "iu"),
    score: staticSegments * 100 + requiredParameters * 10 + normalized.length,
  };
}

function rsshubConcretePath(entry) {
  const aliased = FOLO_RSSHUB_ROUTE_ALIASES.get(entry.url);
  if (aliased) return aliased;
  return `/${entry.url.replace(/^rsshub:\/\//iu, "").replace(/^\/+/u, "")}`;
}

function containsUnresolvedRoutePlaceholder(value) {
  let route = text(value);
  for (let index = 0; index < 2; index += 1) {
    try {
      const decoded = decodeURIComponent(route);
      if (decoded === route) break;
      route = decoded;
    } catch {
      break;
    }
  }
  return route.includes("*")
    || /:[A-Za-z][A-Za-z0-9_-]*(?:[{][^}]*[}])?(?:[?])?/u.test(route)
    || /[{][^}]+[}]/u.test(route)
    || /[$][{][^}]+[}]/u.test(route);
}

function canRunWithoutServerConfiguration(requirements) {
  return (requirements?.requiredConfigKeys || []).length === 0;
}

function resolveRsshubRoute(entry, routeRows) {
  const concretePath = rsshubConcretePath(entry);
  const matches = routeRows.flatMap((row) => {
    const matcher = routeMatcher(row.fullRoute);
    return matcher.regex.test(concretePath)
      ? [{ ...row, concretePath, matchScore: matcher.score }]
      : [];
  }).sort((left, right) => (
    right.matchScore - left.matchScore
      || left.fullRoute.localeCompare(right.fullRoute)
  ));
  return matches[0] || null;
}

function directPlatformKey(entry, identityIndex) {
  const overridden = FOLO_DIRECT_PLATFORM_OVERRIDES.get(entry.title);
  if (overridden) return overridden;
  const exactUrlKey = uniqueMapValue(identityIndex.byUrl, canonicalHttpUrl(entry.url));
  if (exactUrlKey) return exactUrlKey;
  const siteHost = normalizedHost(entry.siteUrl);
  if (siteHost && !isInfrastructureHost(entry.siteUrl)) {
    const siteHostKey = uniqueMapValue(identityIndex.byHost, siteHost);
    if (siteHostKey) return siteHostKey;
  }
  const matchedTitleKey = uniqueMapValue(
    identityIndex.byName,
    text(entry.title).toLocaleLowerCase(),
  );
  if (matchedTitleKey) return matchedTitleKey;
  const feedHost = normalizedHost(entry.url);
  if (feedHost && !isInfrastructureHost(entry.url)) {
    const feedHostKey = uniqueMapValue(identityIndex.byHost, feedHost);
    if (feedHostKey) return feedHostKey;
  }
  if (/\/weixin\//iu.test(text(entry.url)) || normalizedHost(entry.url) === "wechat2rss.xlab.app") {
    return "wechat";
  }
  if (normalizedHost(entry.url).includes("youtube.com")) {
    return "youtube";
  }
  const titleKey = asciiSlug(entry.title);
  const hostKey = asciiSlug(
    !isInfrastructureHost(entry.siteUrl) ? siteHost : (
      !isInfrastructureHost(entry.url) ? feedHost : ""
    ),
  );
  return hostKey || titleKey || `feed-${sha256(entry.url).slice(0, 8)}`;
}

function foloViewCategory(view) {
  return switchValue(Number(view), {
    1: "social",
    2: "photo",
    3: "video",
  }, "general");
}

function providerConfigKeys(namespaceKey) {
  const rootNamespace = text(namespaceKey).split("/")[0];
  return RSSHUB_PROVIDER_CONFIG.get(rootNamespace) || {
    required: [],
    optional: [],
  };
}

function rsshubRoutePlatformIdentity(namespaceKey, fullRoute, namespace) {
  const routeOverride = RSSHUB_ROUTE_PLATFORM_OVERRIDES.find(
    (item) => item.namespaceKey === namespaceKey && item.routePattern.test(fullRoute),
  );
  if (routeOverride) return routeOverride;
  return {
    platformKey: RSSHUB_PLATFORM_KEY_OVERRIDES.get(namespaceKey) || namespaceKey,
    platformName: text(namespace.name) || namespaceKey,
    homeUrl: homeUrl(namespace.url),
  };
}

function rsshubInstancePlatformKey(logicalUrl, routePlatformKey) {
  return RSSHUB_INSTANCE_PLATFORM_OVERRIDES.get(logicalUrl) || routePlatformKey;
}

function switchValue(value, cases, fallback) {
  return Object.prototype.hasOwnProperty.call(cases, value) ? cases[value] : fallback;
}

function buildCatalog(snapshot) {
  const routeRows = [];
  for (const [namespaceKey, namespace] of Object.entries(snapshot)) {
    for (const [fullRoute, metadata] of Object.entries(namespace.routes || {})) {
      const platformIdentity = rsshubRoutePlatformIdentity(
        namespaceKey,
        fullRoute,
        namespace,
      );
      routeRows.push({
        namespaceKey,
        platformKey: platformIdentity.platformKey,
        platformName: platformIdentity.platformName,
        platformHomeUrl: platformIdentity.homeUrl,
        namespace,
        fullRoute,
        metadata,
      });
    }
  }
  const routesByPlatform = new Map();
  for (const row of routeRows) {
    const routes = routesByPlatform.get(row.platformKey) || [];
    routes.push(row);
    routesByPlatform.set(row.platformKey, routes);
  }
  const platformIds = stableIds(routesByPlatform.keys(), PLATFORM_ID_BASE);
  const channelIds = stableIds(
    routeRows.map((row) => `${row.namespaceKey}:${row.fullRoute}`),
    CHANNEL_ID_BASE,
  );
  const platforms = [...routesByPlatform.entries()].map(([platformKey, routes]) => {
    const categories = sourceCategories(routes[0].namespace, routes);
    return {
      id: platformIds.get(platformKey),
      key: platformKey,
      name: routes[0].platformName || platformKey,
      homeUrl: routes[0].platformHomeUrl,
      type: platformType(categories),
      categories,
      heat: Number(routes[0].namespace.heat || 0),
      routeCount: routes.length,
    };
  }).sort((left, right) => left.key.localeCompare(right.key));
  const channels = routeRows.map((row, index) => {
    const params = routeParameters(row.fullRoute);
    const features = row.metadata.features || {};
    const requirements = runtimeRequirements(features, row.namespaceKey);
    const schema = templateSchema(row.fullRoute, row.metadata, {
      ...row.namespace,
      name: row.platformName,
      url: row.platformHomeUrl,
    }, requirements);
    const fixed = params.length === 0 && !containsUnresolvedRoutePlaceholder(row.fullRoute);
    const routeTemplate = normalizedRouteTemplate(row.fullRoute);
    const followable = fixed && canRunWithoutServerConfiguration(requirements);
    const config = {
      schemaVersion: "inspiration-channel-v1",
      providerType: "rsshub",
      route: routeTemplate,
      routeTemplate,
      sourceName: text(row.metadata.name) || routeTemplate,
      requiresInstantiation: !fixed,
      rsshubMetadata: {
        snapshotVersion: "2026-07-18",
        namespace: row.namespaceKey,
        path: text(row.metadata.path),
        originalRouteTemplate: row.fullRoute,
        example: text(row.metadata.example),
        description: text(row.metadata.description),
        categories: list(row.metadata.categories),
        maintainers: list(row.metadata.maintainers),
        location: text(row.metadata.location),
        heat: Number(row.metadata.heat || 0),
        testCode: Number(row.metadata.test?.code ?? -1),
        runtimeRequirements: requirements,
      },
    };
    const requirementLabels = [
      requirements.requireConfig ? "需要 RSSHub 服务端配置" : "",
      requirements.requirePuppeteer ? "需要 RSSHub 浏览器能力" : "",
      requirements.antiCrawler ? "上游存在反爬限制" : "",
    ].filter(Boolean);
    return {
      id: channelIds.get(`${row.namespaceKey}:${row.fullRoute}`),
      platformKey: row.platformKey,
      key: channelKey(row.namespaceKey, row.fullRoute),
      name: text(row.metadata.name) || row.fullRoute,
      description: requirementLabels.length
        ? `${requirementLabels.join("；")}。`
        : "由 RSSHub 路由目录提供，用户订阅后按需采集。",
      entryType: fixed ? "executable_channel" : "route_template",
      followable,
      collectPolicy: followable ? "on_follow" : "manual",
      lifecycleStatus: followable ? "active" : "paused",
      schema,
      config,
      configHash: sha256(JSON.stringify(config)),
      compliance: {
        validationStatus: !fixed
          ? "REQUIRES_CONFIGURATION"
          : followable ? "PROVIDER_RUNTIME_REQUIRED" : "REQUIRES_SERVER_CONFIGURATION",
        reasonCode: !fixed
          ? "template_instance_parameters_required"
          : followable ? "rsshub_provider_required" : "rsshub_provider_configuration_required",
        runtimeRequirements: requirements,
      },
      sortWeight: 30_000 + index,
      metadata: {
        generatedFoloRsshubCatalog: true,
        snapshotVersion: "2026-07-18",
        namespace: row.namespaceKey,
        fullRoute: row.fullRoute,
        normalizedRouteTemplate: routeTemplate,
        routeName: text(row.metadata.name),
        routeCategories: list(row.metadata.categories),
        maintainers: list(row.metadata.maintainers),
        heat: Number(row.metadata.heat || 0),
        runtimeRequirements: requirements,
      },
    };
  }).sort((left, right) => (
    left.platformKey.localeCompare(right.platformKey)
      || left.sortWeight - right.sortWeight
  ));
  return { platforms, channels, routeRows, channelIds };
}

function buildFoloCatalog(foloSnapshot, rsshubCatalog, platformIdentityIndex) {
  const sourceEntries = list(foloSnapshot.entries);
  const rsshubEntriesByUrl = new Map(
    sourceEntries
      .filter((entry) => text(entry.url).startsWith("rsshub://"))
      .map((entry) => [text(entry.url), { ...entry, url: text(entry.url) }]),
  );
  const replacementRows = [];
  for (const entry of sourceEntries.filter((row) => FOLO_DIRECT_REPLACEMENTS.has(text(row.url)))) {
    const replacementUrl = FOLO_DIRECT_REPLACEMENTS.get(text(entry.url));
    replacementRows.push({
      originalUrl: text(entry.url),
      replacementUrl,
      title: text(entry.title),
    });
    if (replacementUrl.startsWith("rsshub://") && !rsshubEntriesByUrl.has(replacementUrl)) {
      rsshubEntriesByUrl.set(replacementUrl, {
        ...entry,
        url: replacementUrl,
        sourceKeys: [...new Set([...list(entry.sourceKeys), "replacement"])],
        replacementFor: text(entry.url),
      });
    }
  }

  const unresolvedRsshub = [];
  const rsshubRows = [...rsshubEntriesByUrl.values()].map((entry) => {
    const route = resolveRsshubRoute(entry, rsshubCatalog.routeRows);
    if (!route || containsUnresolvedRoutePlaceholder(route.concretePath)) {
      unresolvedRsshub.push({ url: entry.url, title: entry.title });
      return null;
    }
    const requirements = runtimeRequirements(route.metadata.features || {}, route.namespaceKey);
    const followable = canRunWithoutServerConfiguration(requirements);
    const routeTemplate = normalizedRouteTemplate(route.fullRoute);
    const config = {
      schemaVersion: "inspiration-channel-v1",
      providerType: "rsshub",
      route: route.concretePath,
      routeTemplate,
      sourceName: text(entry.title) || text(route.metadata.name) || route.concretePath,
      requiresInstantiation: false,
      foloCatalog: {
        sourceUrl: entry.url,
        sourceKeys: list(entry.sourceKeys),
        foloFeedIds: list(entry.foloFeedIds),
        replacementFor: text(entry.replacementFor),
      },
      rsshubMetadata: {
        snapshotVersion: "2026-07-18",
        namespace: route.namespaceKey,
        path: text(route.metadata.path),
        originalRouteTemplate: route.fullRoute,
        runtimeRequirements: requirements,
      },
    };
    return {
      logicalUrl: entry.url,
      platformKey: rsshubInstancePlatformKey(entry.url, route.platformKey),
      templateChannelId: rsshubCatalog.channelIds.get(
        `${route.namespaceKey}:${route.fullRoute}`,
      ),
      templateRoute: routeTemplate,
      key: foloInstanceChannelKey(entry),
      name: text(entry.title) || text(route.metadata.name) || route.concretePath,
      description: text(entry.description)
        || "Folo 已收录的固定 RSSHub 频道，用户关注后按需采集。",
      homeUrl: text(entry.siteUrl) || homeUrl(route.namespace.url),
      iconUrl: text(entry.image),
      instanceParameterHash: sha256(route.concretePath),
      config,
      configHash: sha256(JSON.stringify(config)),
      followable,
      category: foloViewCategory(entry.view),
      metadata: {
        generatedFoloChannelCatalog: true,
        catalogType: "rsshub_instance",
        snapshotVersion: "2026-07-18",
        foloUrl: entry.url,
        replacementFor: text(entry.replacementFor),
        matchedRoute: route.fullRoute,
        normalizedRouteTemplate: routeTemplate,
        concreteRoute: route.concretePath,
        requiredProviderConfigKeys: requirements.requiredConfigKeys,
        optionalProviderConfigKeys: requirements.optionalConfigKeys,
        followable,
        sourceKeys: list(entry.sourceKeys),
        foloFeedIds: list(entry.foloFeedIds),
      },
    };
  }).filter(Boolean);

  const directByCanonicalUrl = new Map();
  const unsupportedDirect = [];
  for (const entry of sourceEntries.filter((row) => /^https?:\/\//iu.test(text(row.url)))) {
    const sourceUrl = text(entry.url);
    if (FOLO_UNRECOVERABLE_DIRECT_FEEDS.has(sourceUrl)) {
      unsupportedDirect.push({
        url: sourceUrl,
        title: text(entry.title),
        reason: FOLO_UNRECOVERABLE_DIRECT_FEEDS.get(sourceUrl),
      });
      continue;
    }
    if (FOLO_DIRECT_REPLACEMENTS.has(sourceUrl)) continue;
    const canonicalUrl = canonicalHttpUrl(sourceUrl);
    const existing = directByCanonicalUrl.get(canonicalUrl);
    if (existing) {
      existing.aliasUrls = [...new Set([...existing.aliasUrls, sourceUrl])];
      existing.sourceKeys = [...new Set([...existing.sourceKeys, ...list(entry.sourceKeys)])];
      existing.foloFeedIds = [...new Set([
        ...existing.foloFeedIds,
        ...list(entry.foloFeedIds),
      ])];
      continue;
    }
    directByCanonicalUrl.set(canonicalUrl, {
      ...entry,
      url: canonicalUrl,
      aliasUrls: sourceUrl === canonicalUrl ? [] : [sourceUrl],
      sourceKeys: list(entry.sourceKeys),
      foloFeedIds: list(entry.foloFeedIds),
    });
  }
  const directEntries = [...directByCanonicalUrl.values()];
  const directPlatformIds = stableIds(
    new Set(directEntries.map((entry) => directPlatformKey(entry, platformIdentityIndex))),
    FOLO_DIRECT_PLATFORM_ID_BASE,
  );
  const directChannelIds = stableIds(
    directEntries.map((entry) => entry.url),
    FOLO_DIRECT_CHANNEL_ID_BASE,
  );
  const directPlatformsByKey = new Map();
  const directChannels = directEntries.map((entry, index) => {
    const platformKey = directPlatformKey(entry, platformIdentityIndex);
    const category = foloViewCategory(entry.view);
    const platformHomeUrl = directPlatformHomeUrl(entry, platformKey, platformIdentityIndex);
    const platform = directPlatformsByKey.get(platformKey) || {
      id: directPlatformIds.get(platformKey),
      key: platformKey,
      name: text(entry.title) || platformKey,
      homeUrl: platformHomeUrl,
      type: platformType([category]),
      category,
      sourceUrls: [],
      logoSourceUrls: [],
    };
    platform.homeUrl ||= platformHomeUrl;
    platform.sourceUrls = [...new Set([
      ...platform.sourceUrls,
      entry.url,
      ...list(entry.aliasUrls),
      platformHomeUrl,
    ].filter(Boolean))];
    platform.logoSourceUrls = [...new Set([
      ...platform.logoSourceUrls,
      text(entry.image),
    ].filter(Boolean))];
    directPlatformsByKey.set(platformKey, platform);
    const config = {
      schemaVersion: "inspiration-channel-v1",
      providerType: "direct",
      feedUrl: entry.url,
      sourceName: text(entry.title) || entry.url,
      feedKind: "subscription",
      foloCatalog: {
        sourceUrl: entry.url,
        aliasUrls: list(entry.aliasUrls),
        sourceKeys: entry.sourceKeys,
        foloFeedIds: entry.foloFeedIds,
      },
    };
    return {
      id: directChannelIds.get(entry.url),
      platformKey,
      key: foloDirectChannelKey(entry),
      name: text(entry.title) || entry.url,
      description: text(entry.description)
        || `${text(entry.title) || "该频道"}的最新订阅内容。`,
      iconUrl: text(entry.image),
      sourceUrl: entry.url,
      sourceUrlHash: sha256(entry.url),
      homeUrl: platformHomeUrl,
      config,
      configHash: sha256(JSON.stringify(config)),
      category,
      sortWeight: 40_000 + index,
      metadata: {
        generatedFoloChannelCatalog: true,
        catalogType: "direct_feed",
        snapshotVersion: "2026-07-18",
        foloUrl: entry.url,
        aliasUrls: list(entry.aliasUrls),
        sourceKeys: entry.sourceKeys,
        foloFeedIds: entry.foloFeedIds,
      },
    };
  });
  const directPlatforms = [...directPlatformsByKey.values()]
    .sort((left, right) => left.key.localeCompare(right.key));
  const relationKeys = directPlatforms.map((platform) => `${platform.key}:${platform.category}`);
  const relationIds = stableIds(relationKeys, FOLO_DIRECT_RELATION_ID_BASE);
  const directRelations = directPlatforms.map((platform) => ({
    id: relationIds.get(`${platform.key}:${platform.category}`),
    platformKey: platform.key,
    industryKey: platform.category,
  }));
  const rsshubInstanceIds = stableIds(
    rsshubRows.map((row) => row.logicalUrl),
    FOLO_INSTANCE_CHANNEL_ID_BASE,
  );
  rsshubRows.forEach((row, index) => {
    row.id = rsshubInstanceIds.get(row.logicalUrl);
    row.sortWeight = 35_000 + index;
  });

  return {
    rsshubInstances: rsshubRows,
    directPlatforms,
    directChannels,
    directRelations,
    coverage: {
      schemaVersion: "folo-channel-coverage-v1",
      snapshotDate: "2026-07-18",
      sourceVersion: text(foloSnapshot.sourceVersion),
      summary: {
        sourceEntries: sourceEntries.length,
        sourceRsshubEntries: sourceEntries.filter(
          (entry) => text(entry.url).startsWith("rsshub://"),
        ).length,
        executableRsshubInstances: rsshubRows.length,
        sourceDirectFeedEntries: sourceEntries.filter(
          (entry) => /^https?:\/\//iu.test(text(entry.url)),
        ).length,
        executableDirectFeeds: directChannels.length,
        replacementMappings: replacementRows.length,
        unrecoverableStaleFeeds: unsupportedDirect.length,
        internalEntries: sourceEntries.filter(
          (entry) => FOLO_INTERNAL_URLS.has(text(entry.url)),
        ).length,
        unresolvedRsshubEntries: unresolvedRsshub.length,
        logicallyCoveredEntries:
          sourceEntries.length
          - unsupportedDirect.length
          - sourceEntries.filter((entry) => FOLO_INTERNAL_URLS.has(text(entry.url))).length,
      },
      replacements: replacementRows,
      unsupportedDirect,
      unresolvedRsshub,
    },
  };
}

function buildRsshubTopFeedCatalog(rsshubCatalog, foloCatalog) {
  const excludedUrls = new Set(
    foloCatalog.rsshubInstances.map((channel) => channel.logicalUrl),
  );
  const usableUrls = new Set();
  const seenUrls = new Set();
  const rows = [];
  let invalidRouteCount = 0;
  let duplicateCount = 0;
  let fixedRouteCount = 0;
  const foloOverlapUrls = new Set();
  for (const sourceRoute of rsshubCatalog.routeRows) {
    for (const feed of list(sourceRoute.metadata.topFeeds)) {
      const logicalUrl = text(feed.url);
      if (text(feed.errorMessage) || !logicalUrl.startsWith("rsshub://")) {
        continue;
      }
      usableUrls.add(logicalUrl);
      if (excludedUrls.has(logicalUrl)) {
        foloOverlapUrls.add(logicalUrl);
        continue;
      }
      if (seenUrls.has(logicalUrl)) {
        duplicateCount += 1;
        continue;
      }
      seenUrls.add(logicalUrl);
      const concretePath = rsshubConcretePath(feed);
      if (containsUnresolvedRoutePlaceholder(concretePath)) {
        invalidRouteCount += 1;
        continue;
      }
      const resolvedRoute = routeMatcher(sourceRoute.fullRoute).regex.test(
        concretePath,
      )
        ? { ...sourceRoute, concretePath }
        : resolveRsshubRoute(feed, rsshubCatalog.routeRows);
      if (!resolvedRoute) {
        invalidRouteCount += 1;
        continue;
      }
      const routeTemplate = normalizedRouteTemplate(resolvedRoute.fullRoute);
      if (routeParameters(resolvedRoute.fullRoute).length === 0
          && resolvedRoute.concretePath.replace(/\/+$/u, "")
            === routeTemplate.replace(/\/+$/u, "")) {
        fixedRouteCount += 1;
        continue;
      }
      const requirements = runtimeRequirements(
        resolvedRoute.metadata.features || {},
        resolvedRoute.namespaceKey,
      );
      const followable = canRunWithoutServerConfiguration(requirements);
      const config = {
        schemaVersion: "inspiration-channel-v1",
        providerType: "rsshub",
        route: resolvedRoute.concretePath,
        routeTemplate,
        sourceName: text(feed.title)
          || text(resolvedRoute.metadata.name)
          || resolvedRoute.concretePath,
        requiresInstantiation: false,
        rsshubCatalog: {
          sourceUrl: logicalUrl,
          feedId: text(feed.id),
          snapshotStatus: "NO_ERROR",
        },
        rsshubMetadata: {
          snapshotVersion: "2026-07-18",
          namespace: resolvedRoute.namespaceKey,
          path: text(resolvedRoute.metadata.path),
          originalRouteTemplate: resolvedRoute.fullRoute,
          runtimeRequirements: requirements,
        },
      };
      const categories = sourceCategories(resolvedRoute.namespace, [resolvedRoute]);
      rows.push({
        logicalUrl,
        platformKey: rsshubInstancePlatformKey(logicalUrl, resolvedRoute.platformKey),
        templateChannelId: rsshubCatalog.channelIds.get(
          `${resolvedRoute.namespaceKey}:${resolvedRoute.fullRoute}`,
        ),
        templateRoute: routeTemplate,
        key: rsshubTopFeedChannelKey(feed),
        name: text(feed.title)
          || text(resolvedRoute.metadata.name)
          || resolvedRoute.concretePath,
        description: text(feed.description)
          || "RSSHub 热门目录中已验证无错误的具体订阅频道。",
        homeUrl: text(feed.siteUrl) || homeUrl(resolvedRoute.namespace.url),
        iconUrl: text(feed.image),
        instanceParameterHash: sha256(resolvedRoute.concretePath),
        config,
        configHash: sha256(JSON.stringify(config)),
        followable,
        category: categories[0] || "general",
        metadata: {
          generatedRsshubTopFeedCatalog: true,
          catalogType: "rsshub_top_feed",
          snapshotVersion: "2026-07-18",
          rsshubUrl: logicalUrl,
          rsshubFeedId: text(feed.id),
          matchedRoute: resolvedRoute.fullRoute,
          normalizedRouteTemplate: routeTemplate,
          concreteRoute: resolvedRoute.concretePath,
          requiredProviderConfigKeys: requirements.requiredConfigKeys,
          optionalProviderConfigKeys: requirements.optionalConfigKeys,
          followable,
        },
      });
    }
  }
  const ids = stableIds(
    rows.map((row) => row.logicalUrl),
    RSSHUB_TOP_FEED_CHANNEL_ID_BASE,
  );
  rows.forEach((row, index) => {
    row.id = ids.get(row.logicalUrl);
    row.sortWeight = 36_000 + index;
  });
  return {
    channels: rows,
    summary: {
      usableUniqueTopFeeds: usableUrls.size,
      importedTopFeeds: rows.length,
      skippedFoloFixedInstances: foloOverlapUrls.size,
      skippedDuplicateTopFeeds: duplicateCount,
      skippedFixedRouteTopFeeds: fixedRouteCount,
      unresolvedTopFeeds: invalidRouteCount,
    },
  };
}

function mergePlatformInventory(target, incoming) {
  const platformKey = text(incoming.platformKey);
  if (!platformKey) return;
  const existing = target.get(platformKey);
  const homeUrlValue = rootHttpUrl(incoming.homeUrl);
  const sourceUrls = [
    ...list(existing?.sourceUrls),
    ...list(incoming.sourceUrls),
    homeUrlValue,
  ].map(homeUrl).filter(Boolean);
  const logoSourceUrls = [
    ...list(existing?.logoSourceUrls),
    ...list(incoming.logoSourceUrls),
  ].map(homeUrl).filter(Boolean);
  const mergedHomeUrl = rootHttpUrl(existing?.homeUrl) || homeUrlValue;
  target.set(platformKey, {
    platformKey,
    platformName: text(existing?.platformName) || text(incoming.platformName) || platformKey,
    homeUrl: mergedHomeUrl,
    resolvedHost: normalizedHost(mergedHomeUrl),
    sourceUrls: [...new Set(sourceUrls)].sort(),
    logoSourceUrls: [...new Set(logoSourceUrls)].sort(),
  });
}

function buildFinalPlatformLogoInventory(
  baseInventory,
  rsshubCatalog,
  foloCatalog,
  snapshotHash,
  foloSnapshotHash,
) {
  const platforms = new Map();
  for (const platform of list(baseInventory.platforms)) {
    mergePlatformInventory(platforms, platform);
  }
  for (const platform of ADDITIONAL_PLATFORM_IDENTITIES) {
    mergePlatformInventory(platforms, platform);
  }
  for (const platform of rsshubCatalog.platforms) {
    mergePlatformInventory(platforms, {
      platformKey: platform.key,
      platformName: platform.name,
      homeUrl: platform.homeUrl,
      sourceUrls: [platform.homeUrl],
      logoSourceUrls: [],
    });
  }
  for (const platform of foloCatalog.directPlatforms) {
    mergePlatformInventory(platforms, {
      platformKey: platform.key,
      platformName: platform.name,
      homeUrl: platform.homeUrl,
      sourceUrls: platform.sourceUrls,
      logoSourceUrls: platform.logoSourceUrls,
    });
  }
  const rows = [...platforms.values()]
    .sort((left, right) => left.platformKey.localeCompare(right.platformKey));
  return {
    schemaVersion: "hotspot-platform-logo-inventory-v2",
    baseInventorySha256: sha256(fs.readFileSync(basePlatformLogoInventoryPath)),
    rsshubSnapshotSha256: snapshotHash,
    referenceChannelSnapshotSha256: foloSnapshotHash,
    platformCount: rows.length,
    platforms: rows,
  };
}

function platformRows(platforms) {
  return platforms.map((platform, index) => (
    `    (${platform.id}::bigint, ${sqlText(platform.key)}, ${sqlText(boundedText(platform.name, 255))}, `
    + `${sqlText(platform.type)}, 'foreign', false, true, ${sqlText(platform.homeUrl)}, ${index + 30_000}, `
    + `${sqlJson({
      generatedFoloRsshubCatalog: true,
      snapshotVersion: "2026-07-18",
      routeCount: platform.routeCount,
      heat: platform.heat,
      sourceCategoryKeys: platform.categories,
    })})`
  )).join(",\n");
}

function channelRows(channels) {
  return channels.map((channel) => (
    `    (${channel.id}::bigint, ${sqlText(channel.platformKey)}, ${sqlText(channel.key)}, `
    + `${sqlText(boundedText(channel.name, 255))}, ${sqlText(channel.description)}, ${sqlText(channel.entryType)}, `
    + `${bool(channel.followable)}, ${sqlText(channel.collectPolicy)}, `
    + `${sqlJson(channel.schema)}, ${sqlText(channel.configHash)}, ${sqlJson(channel.config)}, `
    + `${sqlText(channel.lifecycleStatus)}, ${sqlJson(channel.compliance)}, `
    + `${channel.sortWeight}, ${sqlJson(channel.metadata)})`
  )).join(",\n");
}

function publicHotlistCapabilityRows() {
  return [
    ...PUBLIC_HOTLIST_RSSHUB_ROUTES.map(([route, reason, refreshIntervalSeconds]) => ({
      providerType: "rsshub_route",
      sourceIdentity: route,
      reason,
      refreshIntervalSeconds,
      priority: 450,
      evidence: {
        policyVersion: PUBLIC_HOTLIST_POLICY_VERSION,
        sourceType: "rsshub_route",
        route,
        reason,
      },
    })),
    ...PUBLIC_HOTLIST_DIRECT_FEEDS.map(([sourceUrl, reason, refreshIntervalSeconds]) => ({
      providerType: "direct_feed",
      sourceIdentity: sha256(sourceUrl),
      reason,
      refreshIntervalSeconds,
      priority: 450,
      evidence: {
        policyVersion: PUBLIC_HOTLIST_POLICY_VERSION,
        sourceType: "direct_feed",
        sourceUrl,
        reason,
      },
    })),
  ].map((row) => (
    `    (${sqlText(row.providerType)}, ${sqlText(row.sourceIdentity)}, `
    + `${sqlText(row.reason)}, ${row.refreshIntervalSeconds}, ${row.priority}, `
    + `${sqlJson(row.evidence)})`
  )).join(",\n");
}

function relationRows(platforms) {
  const relationKeys = [];
  for (const platform of platforms) {
    for (const category of platform.categories) {
      relationKeys.push(`${platform.key}:${category}`);
    }
  }
  const relationIds = stableIds(relationKeys, RELATION_ID_BASE);
  return platforms.flatMap((platform) => (
    platform.categories.map((category, index) => (
      `    (${relationIds.get(`${platform.key}:${category}`)}::bigint, `
      + `${sqlText(platform.key)}, ${sqlText(category)}, ${bool(index === 0)}, `
      + `${sqlJson({
        schemaVersion: "folo-rsshub-platform-category-v1",
        snapshotVersion: "2026-07-18",
        namespace: platform.key,
        category,
      })})`
    ))
  )).join(",\n");
}

function foloInstanceRows(channels) {
  return channels.map((channel) => (
    `    (${channel.id}::bigint, ${sqlText(channel.platformKey)}, `
    + `${sqlText(channel.templateRoute)}, ${sqlText(channel.key)}, `
    + `${sqlText(boundedText(channel.name, 255))}, ${sqlText(channel.description)}, ${sqlText(channel.iconUrl)}, `
    + `${sqlText(channel.instanceParameterHash)}, ${sqlText(channel.homeUrl)}, `
    + `${sqlText(channel.configHash)}, ${sqlJson(channel.config)}, ${bool(channel.followable)}, ${channel.sortWeight}, `
    + `${sqlJson(channel.metadata)})`
  )).join(",\n");
}

function foloDirectPlatformRows(platforms) {
  return platforms.map((platform, index) => (
    `    (${platform.id}::bigint, ${sqlText(platform.key)}, ${sqlText(boundedText(platform.name, 255))}, `
    + `${sqlText(platform.type)}, 'foreign', false, true, ${sqlText(platform.homeUrl)}, ${40_000 + index}, `
    + `${sqlJson({
      generatedFoloChannelCatalog: true,
      catalogType: "direct_feed_platform",
      snapshotVersion: "2026-07-18",
      category: platform.category,
    })})`
  )).join(",\n");
}

function foloDirectChannelRows(channels) {
  return channels.map((channel) => (
    `    (${channel.id}::bigint, ${sqlText(channel.platformKey)}, ${sqlText(channel.key)}, `
    + `${sqlText(boundedText(channel.name, 255))}, ${sqlText(channel.description)}, ${sqlText(channel.iconUrl)}, `
    + `${sqlText(channel.sourceUrl)}, ${sqlText(channel.sourceUrlHash)}, `
    + `${sqlText(channel.homeUrl)}, ${sqlText(channel.configHash)}, ${sqlJson(channel.config)}, `
    + `${channel.sortWeight}, ${sqlJson(channel.metadata)})`
  )).join(",\n");
}

function foloDirectRelationRows(relations) {
  return relations.map((relation) => (
    `    (${relation.id}::bigint, ${sqlText(relation.platformKey)}, `
    + `${sqlText(relation.industryKey)})`
  )).join(",\n");
}

function buildSql(
  catalog,
  foloCatalog,
  rsshubTopFeedCatalog,
  snapshotHash,
  foloSnapshotHash,
) {
  const rsshubInstances = [
    ...foloCatalog.rsshubInstances,
    ...rsshubTopFeedCatalog.channels,
  ];
  return `${beginMarker}
-- Generated by tools/hotspot-folo-rsshub-seed-generator.mjs. Do not edit this block manually.
-- RSSHub routes snapshot SHA-256: ${snapshotHash}
-- Folo channel snapshot SHA-256: ${foloSnapshotHash}
-- Folo-compatible RSSHub catalog: ${catalog.platforms.length} namespaces, ${catalog.channels.length} routes.
-- Folo executable catalog: ${foloCatalog.rsshubInstances.length} RSSHub instances, ${foloCatalog.directChannels.length} direct feeds.
-- RSSHub usable top-feed catalog: ${rsshubTopFeedCatalog.channels.length} additional executable instances.
BEGIN;

CREATE TEMP TABLE tmp_folo_rsshub_platform_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_platform_name varchar(255),
    f_platform_type varchar(32),
    f_access_region varchar(16),
    f_nsfw boolean,
    f_catalog_visible boolean,
    f_home_url text,
    f_sort_weight integer,
    f_meta_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_folo_rsshub_platform_seed VALUES
${platformRows(catalog.platforms)};

INSERT INTO tb_inspiration_platform (
    f_id, f_platform_key, f_platform_name, f_platform_type,
    f_access_region, f_nsfw, f_catalog_visible,
    f_home_url, f_alias_json, f_sort_weight, f_meta_json
)
SELECT
    seed.f_id, seed.f_platform_key, seed.f_platform_name, seed.f_platform_type,
    seed.f_access_region, seed.f_nsfw, seed.f_catalog_visible,
    seed.f_home_url, '[]'::jsonb,
    seed.f_sort_weight, seed.f_meta_json
FROM tmp_folo_rsshub_platform_seed seed
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_platform target
    WHERE target.f_platform_key = seed.f_platform_key
      AND target.f_deleted = 0
);

UPDATE tb_inspiration_platform target
SET f_home_url = COALESCE(NULLIF(target.f_home_url, ''), seed.f_home_url),
    f_meta_json = target.f_meta_json || seed.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_folo_rsshub_platform_seed seed
WHERE target.f_platform_key = seed.f_platform_key
  AND target.f_deleted = 0;

-- 先清理上一版扩展目录实例；基础清单中已归属到正确平台的 RSSHub 渠道继续保留。
DELETE FROM tb_inspiration_channel target
WHERE target.f_source_scope = 'system'
  AND (
      (target.f_id >= ${FOLO_INSTANCE_CHANNEL_ID_BASE}::bigint
          AND target.f_id < ${FOLO_INSTANCE_CHANNEL_ID_BASE + ID_RANGE}::bigint)
      OR
      (target.f_id >= ${FOLO_DIRECT_CHANNEL_ID_BASE}::bigint
          AND target.f_id < ${FOLO_DIRECT_CHANNEL_ID_BASE + ID_RANGE}::bigint)
      OR
      (target.f_id >= ${RSSHUB_TOP_FEED_CHANNEL_ID_BASE}::bigint
          AND target.f_id < ${RSSHUB_TOP_FEED_CHANNEL_ID_BASE + ID_RANGE}::bigint)
  )
  AND target.f_deleted = 0;

-- 清理旧目录中把平台域名误识别为 RSSHub 路由的非法模板。
DELETE FROM tb_inspiration_channel target
WHERE target.f_source_scope = 'system'
  AND target.f_source_kind = 'rss'
  AND target.f_entry_type = 'route_template'
  AND target.f_deleted = 0
  AND target.f_config_json ->> 'providerType' = 'rsshub'
  AND COALESCE(
      NULLIF(target.f_config_json ->> 'routeTemplate', ''),
      target.f_config_json ->> 'route'
  ) NOT LIKE '/%';

DELETE FROM tb_inspiration_industry_relation relation
WHERE relation.f_target_type = 'channel'
  AND relation.f_match_type <> 'manual'
  AND NOT EXISTS (
      SELECT 1
      FROM tb_inspiration_channel channel
      WHERE channel.f_id = relation.f_target_id
        AND channel.f_deleted = 0
  );

CREATE TEMP TABLE tmp_folo_rsshub_channel_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_channel_key varchar(128),
    f_channel_name varchar(255),
    f_channel_description text,
    f_entry_type varchar(32),
    f_followable boolean,
    f_collect_policy varchar(32),
    f_template_schema_json jsonb,
    f_config_hash varchar(64),
    f_config_json jsonb,
    f_lifecycle_status varchar(32),
    f_compliance_json jsonb,
    f_sort_weight integer,
    f_meta_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_folo_rsshub_channel_seed VALUES
${channelRows(catalog.channels)};

-- 参数模板以 RSSHub 路由为业务主键回写，纠正旧目录中的平台归属、参数提示和运行要求。
UPDATE tb_inspiration_channel target
SET f_platform_id = platform.f_id,
    f_channel_name = seed.f_channel_name,
    f_channel_description = seed.f_channel_description,
    f_subscription_enabled = true,
    f_subscription_catalog_visible = true,
    f_followable = false,
    f_collect_policy = 'manual',
    f_collect_mode = 'rss',
    f_adapter_code = 'generic_rss',
    f_template_version = 'rsshub-2026-07-18',
    f_template_schema_json = seed.f_template_schema_json,
    f_config_schema_version = 'inspiration-channel-v1',
    f_config_status = 'ready',
    f_config_hash = seed.f_config_hash,
    f_config_json = seed.f_config_json,
    f_lifecycle_status = 'paused',
    f_compliance_status = 'allowed',
    f_compliance_json = seed.f_compliance_json,
    f_manual_required = false,
    f_manual_required_reason = 'none',
    f_sort_weight = seed.f_sort_weight,
    f_meta_json = target.f_meta_json || seed.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_folo_rsshub_channel_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
WHERE seed.f_entry_type = 'route_template'
  AND target.f_source_scope = 'system'
  AND target.f_source_kind = 'rss'
  AND target.f_entry_type = 'route_template'
  AND target.f_deleted = 0
  AND target.f_config_json ->> 'providerType' = 'rsshub'
  AND COALESCE(
      NULLIF(target.f_config_json ->> 'routeTemplate', ''),
      target.f_config_json ->> 'route'
  ) = seed.f_config_json ->> 'routeTemplate';

-- 无参数 RSSHub 路由若已由热榜型 RSS 承载，只补订阅能力，不覆盖原有热榜采集配置。
UPDATE tb_inspiration_channel target
SET f_platform_id = platform.f_id,
    f_subscription_enabled = true,
    f_subscription_catalog_visible = true,
    f_followable = seed.f_followable,
    f_collect_policy = CASE
        WHEN target.f_hotlist_enabled THEN target.f_collect_policy
        WHEN seed.f_followable THEN 'on_follow'
        ELSE 'manual'
    END,
    f_lifecycle_status = CASE WHEN seed.f_followable THEN 'active' ELSE 'paused' END,
    f_compliance_status = 'allowed',
    f_meta_json = target.f_meta_json || seed.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_folo_rsshub_channel_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
WHERE seed.f_entry_type = 'executable_channel'
  AND target.f_source_scope = 'system'
  AND target.f_source_kind = 'rss'
  AND target.f_entry_type = 'executable_channel'
  AND target.f_deleted = 0
  AND target.f_config_json ->> 'providerType' = 'rsshub'
  AND COALESCE(
      NULLIF(target.f_config_json ->> 'routeTemplate', ''),
      target.f_config_json ->> 'route'
  ) = seed.f_config_json ->> 'routeTemplate';

-- 同一路由可能同时来自基础参考清单和 RSSHub 全量目录，只保留基础清单中的稳定渠道 ID。
-- 先迁移模板实例和用户关注，再清理 RSSHub 目录生成区间内的重复模板。
CREATE TEMP TABLE tmp_folo_rsshub_route_merge (
    f_duplicate_channel_id bigint PRIMARY KEY,
    f_keeper_channel_id bigint NOT NULL
) ON COMMIT DROP;

INSERT INTO tmp_folo_rsshub_route_merge
SELECT
    duplicate.f_id,
    MIN(keeper.f_id)
FROM tb_inspiration_channel duplicate
JOIN tb_inspiration_channel keeper
  ON keeper.f_source_scope = 'system'
 AND keeper.f_source_kind = 'rss'
 AND keeper.f_entry_type = 'route_template'
 AND keeper.f_deleted = 0
 AND keeper.f_id NOT BETWEEN ${CHANNEL_ID_BASE}::bigint
                         AND ${CHANNEL_ID_BASE + ID_RANGE - 1n}::bigint
 AND keeper.f_config_json ->> 'providerType' = 'rsshub'
 AND (
     COALESCE(
         NULLIF(keeper.f_config_json ->> 'routeTemplate', ''),
         keeper.f_config_json ->> 'route'
     ) = COALESCE(
         NULLIF(duplicate.f_config_json ->> 'routeTemplate', ''),
         duplicate.f_config_json ->> 'route'
     )
     OR COALESCE(
         NULLIF(keeper.f_config_json ->> 'routeTemplate', ''),
         keeper.f_config_json ->> 'route'
     ) = duplicate.f_config_json #>> '{rsshubMetadata,originalRouteTemplate}'
 )
WHERE duplicate.f_source_scope = 'system'
  AND duplicate.f_source_kind = 'rss'
  AND duplicate.f_entry_type = 'route_template'
  AND duplicate.f_deleted = 0
  AND duplicate.f_id >= ${CHANNEL_ID_BASE}::bigint
  AND duplicate.f_id < ${CHANNEL_ID_BASE + ID_RANGE}::bigint
  AND duplicate.f_config_json ->> 'providerType' = 'rsshub'
GROUP BY duplicate.f_id;

-- 保留基础目录稳定 ID，但使用 RSSHub 全量目录的标准路由、完整参数 schema 和运行配置。
UPDATE tb_inspiration_channel keeper
SET f_subscription_enabled = true,
    f_template_version = duplicate.f_template_version,
    f_subscription_catalog_visible = true,
    f_followable = duplicate.f_followable,
    f_collect_policy = duplicate.f_collect_policy,
    f_collect_mode = duplicate.f_collect_mode,
    f_adapter_code = duplicate.f_adapter_code,
    f_auth_mode = duplicate.f_auth_mode,
    f_template_schema_json = duplicate.f_template_schema_json,
    f_config_schema_version = duplicate.f_config_schema_version,
    f_config_status = duplicate.f_config_status,
    f_config_hash = duplicate.f_config_hash,
    f_config_json = duplicate.f_config_json,
    f_refresh_interval_seconds = duplicate.f_refresh_interval_seconds,
    f_priority = duplicate.f_priority,
    f_lifecycle_status = duplicate.f_lifecycle_status,
    f_compliance_status = duplicate.f_compliance_status,
    f_compliance_json = duplicate.f_compliance_json,
    f_manual_required = duplicate.f_manual_required,
    f_manual_required_reason = duplicate.f_manual_required_reason,
    f_sort_weight = GREATEST(keeper.f_sort_weight, duplicate.f_sort_weight),
    f_meta_json = keeper.f_meta_json || duplicate.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_folo_rsshub_route_merge merge
JOIN tb_inspiration_channel duplicate
  ON duplicate.f_id = merge.f_duplicate_channel_id
 AND duplicate.f_deleted = 0
WHERE keeper.f_id = merge.f_keeper_channel_id
  AND keeper.f_deleted = 0;

UPDATE tb_inspiration_channel instance
SET f_template_channel_id = merge.f_keeper_channel_id,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_folo_rsshub_route_merge merge
WHERE instance.f_template_channel_id = merge.f_duplicate_channel_id
  AND instance.f_deleted = 0;

DELETE FROM tb_inspiration_user_follow duplicate_follow
USING tmp_folo_rsshub_route_merge merge
WHERE duplicate_follow.f_target_type = 'channel'
  AND duplicate_follow.f_target_id = merge.f_duplicate_channel_id
  AND duplicate_follow.f_deleted = 0
  AND EXISTS (
      SELECT 1
      FROM tb_inspiration_user_follow keeper_follow
      WHERE keeper_follow.f_workspace_id = duplicate_follow.f_workspace_id
        AND keeper_follow.f_user_id = duplicate_follow.f_user_id
        AND keeper_follow.f_follow_scene = duplicate_follow.f_follow_scene
        AND keeper_follow.f_target_type = 'channel'
        AND keeper_follow.f_target_id = merge.f_keeper_channel_id
        AND keeper_follow.f_deleted = 0
  );

UPDATE tb_inspiration_user_follow user_follow
SET f_target_id = merge.f_keeper_channel_id,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_folo_rsshub_route_merge merge
WHERE user_follow.f_target_type = 'channel'
  AND user_follow.f_target_id = merge.f_duplicate_channel_id
  AND user_follow.f_deleted = 0;

DELETE FROM tb_inspiration_industry_relation relation
USING tmp_folo_rsshub_route_merge merge
WHERE relation.f_target_type = 'channel'
  AND relation.f_target_id = merge.f_duplicate_channel_id
  AND relation.f_deleted = 0;

DELETE FROM tb_inspiration_channel duplicate
USING tmp_folo_rsshub_route_merge merge
WHERE duplicate.f_id = merge.f_duplicate_channel_id
  AND duplicate.f_deleted = 0;

INSERT INTO tb_inspiration_channel (
    f_id, f_source_scope, f_platform_id, f_channel_key, f_channel_name,
    f_channel_description, f_source_kind, f_hotlist_enabled,
    f_subscription_enabled, f_entry_type, f_is_primary_hotlist,
    f_template_version, f_subscription_catalog_visible, f_followable,
    f_collect_policy, f_collect_mode, f_adapter_code, f_auth_mode,
    f_source_url, f_source_url_hash, f_home_url, f_template_schema_json,
    f_config_schema_version, f_config_status, f_config_hash, f_config_json,
    f_credential_profile_key, f_refresh_interval_seconds, f_priority,
    f_lifecycle_status, f_compliance_status, f_compliance_json,
    f_next_collect_time, f_manual_required, f_manual_required_reason,
    f_sort_weight, f_meta_json
)
SELECT
    seed.f_id, 'system', platform.f_id, seed.f_channel_key, seed.f_channel_name,
    seed.f_channel_description, 'rss', false, true, seed.f_entry_type, false,
    'rsshub-2026-07-18', true, seed.f_followable, seed.f_collect_policy,
    'rss', 'generic_rss', 'none', NULL, NULL,
    COALESCE(NULLIF(platform.f_home_url, ''), NULL),
    seed.f_template_schema_json, 'inspiration-channel-v1', 'ready',
    seed.f_config_hash, seed.f_config_json, 'none', 3600, 600,
    seed.f_lifecycle_status, 'allowed', seed.f_compliance_json,
    (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'), false, 'none',
    seed.f_sort_weight, seed.f_meta_json
FROM tmp_folo_rsshub_channel_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_channel existing
    WHERE existing.f_source_scope = 'system'
      AND existing.f_source_kind = 'rss'
      AND existing.f_deleted = 0
      AND existing.f_entry_type = seed.f_entry_type
      AND existing.f_config_json ->> 'providerType' = 'rsshub'
      AND COALESCE(
          NULLIF(existing.f_config_json ->> 'routeTemplate', ''),
          existing.f_config_json ->> 'route'
      ) = COALESCE(
          NULLIF(seed.f_config_json ->> 'routeTemplate', ''),
          seed.f_config_json ->> 'route'
      )
)
ORDER BY seed.f_id;

CREATE TEMP TABLE tmp_folo_rsshub_relation_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_industry_key varchar(64),
    f_is_primary boolean,
    f_evidence_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_folo_rsshub_relation_seed VALUES
${relationRows(catalog.platforms)};

INSERT INTO tb_inspiration_industry_relation (
    f_id, f_target_type, f_target_id, f_target_fingerprint,
    f_industry_id, f_is_primary, f_match_type, f_confidence,
    f_evidence_json, f_classifier_version
)
SELECT
    seed.f_id, 'platform', platform.f_id,
    encode(sha256(convert_to(seed.f_evidence_json::text, 'UTF8')), 'hex'),
    industry.f_id, seed.f_is_primary, 'official', 0.9000,
    seed.f_evidence_json, 'folo-rsshub-route-catalog-v1'
FROM tmp_folo_rsshub_relation_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
JOIN tb_inspiration_industry industry
  ON industry.f_classification_scope = 'source'
 AND industry.f_industry_key = seed.f_industry_key
 AND industry.f_deleted = 0
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_industry_relation existing
    WHERE existing.f_target_type = 'platform'
      AND existing.f_target_id = platform.f_id
      AND existing.f_deleted = 0
);

CREATE TEMP TABLE tmp_folo_instance_channel_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_template_route text,
    f_channel_key varchar(128),
    f_channel_name varchar(255),
    f_channel_description text,
    f_icon_source_url text,
    f_instance_parameter_hash varchar(64),
    f_home_url text,
    f_config_hash varchar(64),
    f_config_json jsonb,
    f_followable boolean,
    f_sort_weight integer,
    f_meta_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_folo_instance_channel_seed VALUES
${foloInstanceRows(rsshubInstances)};

-- 已存在的相同具体 RSSHub 路由直接升级为可订阅频道，避免固定推荐、热门实例和热榜型 RSS 重复建档。
UPDATE tb_inspiration_channel target
SET f_platform_id = platform.f_id,
    f_channel_description = COALESCE(
        NULLIF(target.f_channel_description, ''),
        seed.f_channel_description
    ),
    f_icon_source_url = COALESCE(
        NULLIF(target.f_icon_source_url, ''),
        NULLIF(seed.f_icon_source_url, '')
    ),
    f_subscription_enabled = true,
    f_subscription_catalog_visible = true,
    f_followable = seed.f_followable,
    f_collect_policy = CASE
        WHEN target.f_hotlist_enabled THEN target.f_collect_policy
        WHEN seed.f_followable THEN 'on_follow'
        ELSE 'manual'
    END,
    f_template_channel_id = CASE
        WHEN template.f_id = target.f_id THEN target.f_template_channel_id
        ELSE template.f_id
    END,
    f_instance_parameter_hash = COALESCE(
        target.f_instance_parameter_hash,
        seed.f_instance_parameter_hash
    ),
    f_lifecycle_status = CASE WHEN seed.f_followable THEN 'active' ELSE 'paused' END,
    f_compliance_status = 'allowed',
    f_meta_json = target.f_meta_json || seed.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_folo_instance_channel_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
JOIN LATERAL (
    SELECT candidate.f_id
    FROM tb_inspiration_channel candidate
    WHERE candidate.f_source_scope = 'system'
      AND candidate.f_source_kind = 'rss'
      AND candidate.f_deleted = 0
      AND candidate.f_config_json ->> 'providerType' = 'rsshub'
      AND COALESCE(
          NULLIF(candidate.f_config_json ->> 'routeTemplate', ''),
          candidate.f_config_json ->> 'route'
      ) = seed.f_template_route
    ORDER BY
        CASE WHEN candidate.f_entry_type = 'route_template' THEN 0 ELSE 1 END,
        candidate.f_id
    LIMIT 1
) template ON true
WHERE target.f_source_scope = 'system'
  AND target.f_source_kind = 'rss'
  AND target.f_deleted = 0
  AND target.f_config_json ->> 'providerType' = 'rsshub'
  AND target.f_config_json ->> 'route' = seed.f_config_json ->> 'route';

INSERT INTO tb_inspiration_channel (
    f_id, f_source_scope, f_platform_id, f_channel_key, f_channel_name,
    f_channel_description, f_icon_source_url, f_source_kind,
    f_hotlist_enabled, f_subscription_enabled, f_entry_type,
    f_is_primary_hotlist, f_template_channel_id, f_template_version,
    f_instance_parameter_hash, f_subscription_catalog_visible, f_followable,
    f_collect_policy, f_collect_mode, f_adapter_code, f_auth_mode,
    f_home_url, f_template_schema_json, f_config_schema_version,
    f_config_status, f_config_hash, f_config_json, f_credential_profile_key,
    f_refresh_interval_seconds, f_priority, f_lifecycle_status,
    f_compliance_status, f_compliance_json, f_next_collect_time,
    f_manual_required, f_manual_required_reason, f_sort_weight, f_meta_json
)
SELECT
    seed.f_id, 'system', platform.f_id, seed.f_channel_key, seed.f_channel_name,
    seed.f_channel_description, NULLIF(seed.f_icon_source_url, ''), 'rss',
    false, true, 'executable_channel', false, template.f_id,
    'rsshub-catalog-2026-07-18', seed.f_instance_parameter_hash, true, seed.f_followable,
    CASE WHEN seed.f_followable THEN 'on_follow' ELSE 'manual' END, 'rss', 'generic_rss', 'none',
    NULLIF(seed.f_home_url, ''), '{}'::jsonb, 'inspiration-channel-v1',
    'ready', seed.f_config_hash, seed.f_config_json, 'none',
    3600, 500, CASE WHEN seed.f_followable THEN 'active' ELSE 'paused' END, 'allowed',
    jsonb_build_object(
        'validationStatus', 'PROVIDER_RUNTIME_REQUIRED',
        'reasonCode', 'rsshub_catalog_instance',
        'providerType', 'rsshub',
        'requiredConfigKeys',
            seed.f_config_json #> '{rsshubMetadata,runtimeRequirements,requiredConfigKeys}',
        'optionalConfigKeys',
            seed.f_config_json #> '{rsshubMetadata,runtimeRequirements,optionalConfigKeys}'
    ),
    (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'), false, 'none',
    seed.f_sort_weight, seed.f_meta_json
FROM tmp_folo_instance_channel_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
JOIN LATERAL (
    SELECT candidate.f_id
    FROM tb_inspiration_channel candidate
    WHERE candidate.f_source_scope = 'system'
      AND candidate.f_source_kind = 'rss'
      AND candidate.f_deleted = 0
      AND candidate.f_config_json ->> 'providerType' = 'rsshub'
      AND COALESCE(
          NULLIF(candidate.f_config_json ->> 'routeTemplate', ''),
          candidate.f_config_json ->> 'route'
      ) = seed.f_template_route
    ORDER BY
        CASE WHEN candidate.f_entry_type = 'route_template' THEN 0 ELSE 1 END,
        candidate.f_id
    LIMIT 1
) template ON true
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_channel existing
    WHERE existing.f_source_scope = 'system'
      AND existing.f_source_kind = 'rss'
      AND existing.f_deleted = 0
      AND existing.f_config_json ->> 'providerType' = 'rsshub'
      AND existing.f_config_json ->> 'route' = seed.f_config_json ->> 'route'
);

CREATE TEMP TABLE tmp_folo_direct_platform_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_platform_name varchar(255),
    f_platform_type varchar(32),
    f_access_region varchar(16),
    f_nsfw boolean,
    f_catalog_visible boolean,
    f_home_url text,
    f_sort_weight integer,
    f_meta_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_folo_direct_platform_seed VALUES
${foloDirectPlatformRows(foloCatalog.directPlatforms)};

CREATE TEMP TABLE tmp_folo_direct_channel_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_channel_key varchar(128),
    f_channel_name varchar(255),
    f_channel_description text,
    f_icon_source_url text,
    f_source_url text,
    f_source_url_hash varchar(64),
    f_home_url text,
    f_config_hash varchar(64),
    f_config_json jsonb,
    f_sort_weight integer,
    f_meta_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_folo_direct_channel_seed VALUES
${foloDirectChannelRows(foloCatalog.directChannels)};

INSERT INTO tb_inspiration_platform (
    f_id, f_platform_key, f_platform_name, f_platform_type,
    f_access_region, f_nsfw, f_catalog_visible,
    f_home_url, f_alias_json, f_sort_weight, f_meta_json
)
SELECT
    seed.f_id, seed.f_platform_key, seed.f_platform_name, seed.f_platform_type,
    seed.f_access_region, seed.f_nsfw, seed.f_catalog_visible,
    NULLIF(seed.f_home_url, ''), '[]'::jsonb,
    seed.f_sort_weight, seed.f_meta_json
FROM tmp_folo_direct_platform_seed seed
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_platform existing
    WHERE existing.f_platform_key = seed.f_platform_key
      AND existing.f_deleted = 0
)
AND EXISTS (
    SELECT 1
    FROM tmp_folo_direct_channel_seed channel_seed
    WHERE channel_seed.f_platform_key = seed.f_platform_key
      AND NOT EXISTS (
          SELECT 1
          FROM tb_inspiration_channel existing_channel
          WHERE existing_channel.f_source_scope = 'system'
            AND existing_channel.f_source_kind = 'rss'
            AND existing_channel.f_subscription_enabled = true
            AND existing_channel.f_deleted = 0
            AND (
                existing_channel.f_source_url_hash = channel_seed.f_source_url_hash
                OR regexp_replace(lower(existing_channel.f_source_url), '/+$', '')
                    = regexp_replace(lower(channel_seed.f_source_url), '/+$', '')
            )
      )
);

UPDATE tb_inspiration_channel target
SET f_subscription_enabled = true,
    f_subscription_catalog_visible = true,
    f_followable = true,
    f_collect_policy = CASE
        WHEN target.f_collect_policy = 'manual' THEN 'on_follow'
        ELSE target.f_collect_policy
    END,
    f_lifecycle_status = 'active',
    f_compliance_status = 'allowed',
    f_meta_json = target.f_meta_json || seed.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_folo_direct_channel_seed seed
WHERE target.f_source_scope = 'system'
  AND target.f_source_kind = 'rss'
  AND target.f_deleted = 0
  AND (
      target.f_source_url_hash = seed.f_source_url_hash
      OR regexp_replace(lower(target.f_source_url), '/+$', '')
          = regexp_replace(lower(seed.f_source_url), '/+$', '')
  );

INSERT INTO tb_inspiration_channel (
    f_id, f_source_scope, f_platform_id, f_channel_key, f_channel_name,
    f_channel_description, f_icon_source_url, f_source_kind,
    f_hotlist_enabled, f_subscription_enabled, f_entry_type,
    f_is_primary_hotlist, f_template_version,
    f_subscription_catalog_visible, f_followable, f_collect_policy,
    f_collect_mode, f_adapter_code, f_auth_mode,
    f_source_url, f_source_url_hash, f_home_url, f_template_schema_json,
    f_config_schema_version, f_config_status, f_config_hash, f_config_json,
    f_credential_profile_key, f_refresh_interval_seconds, f_priority,
    f_lifecycle_status, f_compliance_status, f_compliance_json,
    f_next_collect_time, f_manual_required, f_manual_required_reason,
    f_sort_weight, f_meta_json
)
SELECT
    seed.f_id, 'system', platform.f_id, seed.f_channel_key, seed.f_channel_name,
    seed.f_channel_description, NULLIF(seed.f_icon_source_url, ''), 'rss',
    false, true, 'executable_channel', false, 'none',
    true, true, 'on_follow', 'rss', 'generic_rss', 'none',
    seed.f_source_url, seed.f_source_url_hash, NULLIF(seed.f_home_url, ''),
    '{}'::jsonb, 'inspiration-channel-v1', 'ready',
    seed.f_config_hash, seed.f_config_json, 'none', 3600, 600,
    'active', 'allowed',
    jsonb_build_object(
        'validationStatus', 'PASS',
        'reasonCode', 'folo_direct_feed_verified',
        'validationEnvironment', 'folo-catalog-reprobe-2026-07-18'
    ),
    (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'), false, 'none',
    seed.f_sort_weight, seed.f_meta_json
FROM tmp_folo_direct_channel_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_channel existing
    WHERE existing.f_source_scope = 'system'
      AND existing.f_source_kind = 'rss'
      AND existing.f_subscription_enabled = true
      AND existing.f_deleted = 0
      AND (
          existing.f_source_url_hash = seed.f_source_url_hash
          OR regexp_replace(lower(existing.f_source_url), '/+$', '')
              = regexp_replace(lower(seed.f_source_url), '/+$', '')
      )
);

CREATE TEMP TABLE tmp_folo_direct_relation_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_industry_key varchar(64)
) ON COMMIT DROP;

INSERT INTO tmp_folo_direct_relation_seed VALUES
${foloDirectRelationRows(foloCatalog.directRelations)};

INSERT INTO tb_inspiration_industry_relation (
    f_id, f_target_type, f_target_id, f_target_fingerprint,
    f_industry_id, f_is_primary, f_match_type, f_confidence,
    f_evidence_json, f_classifier_version
)
SELECT
    seed.f_id, 'platform', platform.f_id,
    encode(sha256(convert_to(
        seed.f_platform_key || ':' || seed.f_industry_key,
        'UTF8'
    )), 'hex'),
    industry.f_id, true, 'official', 0.9000,
    jsonb_build_object(
        'schemaVersion', 'folo-direct-platform-category-v1',
        'snapshotVersion', '2026-07-18',
        'platformKey', seed.f_platform_key,
        'category', seed.f_industry_key
    ),
    'folo-direct-platform-category-v1'
FROM tmp_folo_direct_relation_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
JOIN tb_inspiration_industry industry
  ON industry.f_classification_scope = 'source'
 AND industry.f_industry_key = seed.f_industry_key
 AND industry.f_deleted = 0
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_industry_relation existing
    WHERE existing.f_target_type = 'platform'
      AND existing.f_target_id = platform.f_id
      AND existing.f_deleted = 0
);

-- 明确具备公共排行语义的固定 Feed 同时进入热榜和订阅；普通时间流 RSS 不做名称推断。
CREATE TEMP TABLE tmp_folo_hotlist_capability_seed (
    f_provider_type varchar(32),
    f_source_identity text,
    f_policy_reason varchar(64),
    f_refresh_interval_seconds integer,
    f_priority integer,
    f_evidence_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_folo_hotlist_capability_seed VALUES
${publicHotlistCapabilityRows()};

WITH previously_managed AS (
    SELECT
        channel.f_id,
        (
            COALESCE(channel.f_config_json, '{}'::jsonb)
                - 'rankingOrder'
                - 'snapshotMode'
                - 'minimumSnapshotItemCount'
                - 'hotlistPolicyVersion'
        ) || jsonb_build_object(
            'feedKind', 'subscription',
            'hotlistEnabled', false,
            'subscriptionEnabled', true
        ) AS f_config_json
    FROM tb_inspiration_channel channel
    WHERE channel.f_deleted = 0
      AND channel.f_source_kind = 'rss'
      AND (
          channel.f_meta_json #>> '{hotlistCapability,policyVersion}'
              = '${PUBLIC_HOTLIST_POLICY_VERSION}'
          OR channel.f_config_json ->> 'route' IN (${RETIRED_PUBLIC_HOTLIST_ROUTE_SQL})
      )
)
UPDATE tb_inspiration_channel channel
SET f_hotlist_enabled = false,
    f_is_primary_hotlist = false,
    f_collect_policy = 'on_follow',
    f_collect_mode = 'rss',
    f_adapter_code = 'generic_rss',
    f_config_json = managed.f_config_json,
    f_config_hash = encode(
        sha256(convert_to(managed.f_config_json::text, 'UTF8')),
        'hex'
    ),
    f_meta_json = COALESCE(channel.f_meta_json, '{}'::jsonb)
        - 'hotlistCapability',
    f_update_time = CURRENT_TIMESTAMP
FROM previously_managed managed
WHERE channel.f_id = managed.f_id;

WITH matched_channel AS (
    SELECT
        channel.f_id,
        seed.f_refresh_interval_seconds,
        seed.f_priority,
        seed.f_evidence_json,
        COALESCE(channel.f_config_json, '{}'::jsonb)
            || jsonb_build_object(
                'feedKind', 'hotlist',
                'rankingOrder', 'feed_order',
                'snapshotMode', 'full',
                'minimumSnapshotItemCount', 1,
                'hotlistEnabled', true,
                'subscriptionEnabled', true,
                'hotlistPolicyVersion', '${PUBLIC_HOTLIST_POLICY_VERSION}'
            ) AS f_config_json
    FROM tmp_folo_hotlist_capability_seed seed
    JOIN tb_inspiration_channel channel
      ON channel.f_source_scope = 'system'
     AND channel.f_source_kind = 'rss'
     AND channel.f_entry_type = 'executable_channel'
     AND channel.f_config_status = 'ready'
     AND channel.f_compliance_status = 'allowed'
     AND channel.f_lifecycle_status = 'active'
     AND channel.f_collect_policy <> 'manual'
     AND channel.f_manual_required = false
     AND channel.f_deleted = 0
     AND (
         (
             seed.f_provider_type = 'rsshub_route'
             AND channel.f_config_json ->> 'providerType' = 'rsshub'
             AND channel.f_config_json ->> 'route' = seed.f_source_identity
         )
         OR (
             seed.f_provider_type = 'direct_feed'
             AND channel.f_source_url_hash = seed.f_source_identity
         )
     )
)
UPDATE tb_inspiration_channel channel
SET f_hotlist_enabled = true,
    f_subscription_enabled = true,
    f_subscription_catalog_visible = true,
    f_followable = true,
    f_collect_policy = 'always',
    f_collect_mode = 'adapter',
    f_adapter_code = 'rss_hotlist_adapter',
    f_config_json = matched.f_config_json,
    f_config_hash = encode(
        sha256(convert_to(matched.f_config_json::text, 'UTF8')),
        'hex'
    ),
    f_refresh_interval_seconds = LEAST(
        channel.f_refresh_interval_seconds,
        matched.f_refresh_interval_seconds
    ),
    f_priority = LEAST(channel.f_priority, matched.f_priority),
    f_next_collect_time = (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'),
    f_meta_json = COALESCE(channel.f_meta_json, '{}'::jsonb)
        || jsonb_build_object(
            'hotlistCapability',
            matched.f_evidence_json
        ),
    f_update_time = CURRENT_TIMESTAMP
FROM matched_channel matched
WHERE channel.f_id = matched.f_id;

DO $$
DECLARE
    policy_seed_count integer;
    eligible_channel_count integer;
    matched_channel_count integer;
BEGIN
    SELECT count(*)
    INTO policy_seed_count
    FROM tmp_folo_hotlist_capability_seed;

    SELECT count(DISTINCT channel.f_id)
    INTO eligible_channel_count
    FROM tmp_folo_hotlist_capability_seed seed
    JOIN tb_inspiration_channel channel
      ON channel.f_source_scope = 'system'
     AND channel.f_source_kind = 'rss'
     AND channel.f_entry_type = 'executable_channel'
     AND channel.f_config_status = 'ready'
     AND channel.f_compliance_status = 'allowed'
     AND channel.f_lifecycle_status = 'active'
     AND channel.f_collect_policy <> 'manual'
     AND channel.f_manual_required = false
     AND channel.f_deleted = 0
     AND (
         (
             seed.f_provider_type = 'rsshub_route'
             AND channel.f_config_json ->> 'providerType' = 'rsshub'
             AND channel.f_config_json ->> 'route' = seed.f_source_identity
         )
         OR (
             seed.f_provider_type = 'direct_feed'
             AND channel.f_source_url_hash = seed.f_source_identity
         )
     );

    SELECT count(*)
    INTO matched_channel_count
    FROM tb_inspiration_channel channel
    WHERE channel.f_deleted = 0
      AND channel.f_hotlist_enabled = true
      AND channel.f_subscription_enabled = true
      AND channel.f_meta_json #>> '{hotlistCapability,policyVersion}'
          = '${PUBLIC_HOTLIST_POLICY_VERSION}';

    IF policy_seed_count <> ${PUBLIC_HOTLIST_POLICY_SEED_COUNT}
       OR matched_channel_count <> eligible_channel_count THEN
        RAISE EXCEPTION
            'Public hotlist Feed policy incomplete: seeds=%, eligible=%, matched=%',
            policy_seed_count,
            eligible_channel_count,
            matched_channel_count;
    END IF;
END
$$;

DELETE FROM tb_inspiration_user_follow follow
WHERE follow.f_target_type = 'platform'
  AND follow.f_deleted = 0
  AND EXISTS (
      SELECT 1
      FROM tb_inspiration_platform platform
      WHERE platform.f_id = follow.f_target_id
        AND platform.f_deleted = 0
        AND (
            COALESCE(platform.f_meta_json ->> 'generatedCatalog', 'false') = 'true'
            OR COALESCE(platform.f_meta_json ->> 'generatedFoloRsshubCatalog', 'false') = 'true'
            OR COALESCE(platform.f_meta_json ->> 'generatedFoloChannelCatalog', 'false') = 'true'
        )
        AND NOT EXISTS (
            SELECT 1
            FROM tb_inspiration_channel channel
            WHERE channel.f_platform_id = platform.f_id
              AND channel.f_deleted = 0
        )
  );

DELETE FROM tb_inspiration_industry_relation relation
WHERE relation.f_target_type = 'platform'
  AND relation.f_deleted = 0
  AND EXISTS (
      SELECT 1
      FROM tb_inspiration_platform platform
      WHERE platform.f_id = relation.f_target_id
        AND platform.f_deleted = 0
        AND (
            COALESCE(platform.f_meta_json ->> 'generatedCatalog', 'false') = 'true'
            OR COALESCE(platform.f_meta_json ->> 'generatedFoloRsshubCatalog', 'false') = 'true'
            OR COALESCE(platform.f_meta_json ->> 'generatedFoloChannelCatalog', 'false') = 'true'
        )
        AND NOT EXISTS (
            SELECT 1
            FROM tb_inspiration_channel channel
            WHERE channel.f_platform_id = platform.f_id
              AND channel.f_deleted = 0
        )
  );

DELETE FROM tb_inspiration_platform platform
WHERE platform.f_deleted = 0
  AND (
      COALESCE(platform.f_meta_json ->> 'generatedCatalog', 'false') = 'true'
      OR COALESCE(platform.f_meta_json ->> 'generatedFoloRsshubCatalog', 'false') = 'true'
      OR COALESCE(platform.f_meta_json ->> 'generatedFoloChannelCatalog', 'false') = 'true'
  )
  AND NOT EXISTS (
      SELECT 1
      FROM tb_inspiration_channel channel
      WHERE channel.f_platform_id = platform.f_id
        AND channel.f_deleted = 0
  );
COMMIT;
${endMarker}`;
}

function replaceBlock(source, generated) {
  const start = source.indexOf(beginMarker);
  const end = source.indexOf(endMarker);
  if (start < 0 || end < start) return `${source.trimEnd()}\n\n${generated}\n`;
  return `${source.slice(0, start)}${generated}${source.slice(end + endMarker.length)}`;
}

function removeGeneratedRange(source, startMarker, endMarker) {
  const start = source.indexOf(startMarker);
  const end = source.indexOf(endMarker, start);
  if (start < 0 || end < 0) {
    throw new Error(`Cannot isolate channel catalog range: ${startMarker}`);
  }
  return `${source.slice(0, start)}${source.slice(end)}`;
}

function channelOnlyGeneratedSql(generated) {
  let result = removeGeneratedRange(
    generated,
    "DELETE FROM tb_inspiration_industry_relation relation\nWHERE relation.f_target_type = 'channel'",
    "CREATE TEMP TABLE tmp_folo_rsshub_channel_seed (",
  );
  result = removeGeneratedRange(
    result,
    "DELETE FROM tb_inspiration_user_follow duplicate_follow",
    "DELETE FROM tb_inspiration_channel duplicate",
  );
  result = removeGeneratedRange(
    result,
    "CREATE TEMP TABLE tmp_folo_rsshub_relation_seed (",
    "CREATE TEMP TABLE tmp_folo_instance_channel_seed (",
  );
  result = removeGeneratedRange(
    result,
    "CREATE TEMP TABLE tmp_folo_direct_relation_seed (",
    "-- 明确具备公共排行语义的固定 Feed",
  );
  result = removeGeneratedRange(
    result,
    "DELETE FROM tb_inspiration_user_follow follow",
    "DELETE FROM tb_inspiration_platform platform",
  );

  for (const forbiddenTable of [
    "tb_inspiration_industry",
    "tb_inspiration_industry_relation",
    "tb_inspiration_user_follow",
  ]) {
    if (result.includes(forbiddenTable)) {
      throw new Error(`Channel catalog modifies forbidden table: ${forbiddenTable}`);
    }
  }
  return result;
}

if (!fs.existsSync(snapshotPath)) {
  throw new Error(`RSSHub routes snapshot not found: ${snapshotPath}`);
}
if (!fs.existsSync(foloCatalogPath)) {
  throw new Error(`Folo channel snapshot not found: ${foloCatalogPath}`);
}
const snapshotSource = fs.readFileSync(snapshotPath, "utf8");
const snapshot = JSON.parse(snapshotSource);
const catalog = buildCatalog(snapshot);
if (!fs.existsSync(basePlatformLogoInventoryPath)) {
  throw new Error(`Base platform logo inventory not found: ${basePlatformLogoInventoryPath}`);
}
const basePlatformLogoInventory = JSON.parse(
  fs.readFileSync(basePlatformLogoInventoryPath, "utf8"),
);
const platformIdentityIndex = buildPlatformIdentityIndex(
  basePlatformLogoInventory,
  catalog,
);
const foloSnapshotSource = fs.readFileSync(foloCatalogPath, "utf8");
const foloSnapshot = JSON.parse(foloSnapshotSource);
const foloCatalog = buildFoloCatalog(
  foloSnapshot,
  catalog,
  platformIdentityIndex,
);
const rsshubTopFeedCatalog = buildRsshubTopFeedCatalog(catalog, foloCatalog);
foloCatalog.coverage.rsshubTopFeeds = rsshubTopFeedCatalog.summary;
if (catalog.platforms.length !== 1680 || catalog.channels.length !== 3251) {
  throw new Error(
    `Unexpected RSSHub snapshot size: ${catalog.platforms.length} namespaces, `
      + `${catalog.channels.length} routes`,
  );
}
if (foloCatalog.coverage.summary.sourceEntries !== 337
    || foloCatalog.coverage.summary.sourceRsshubEntries !== 153
    || foloCatalog.coverage.summary.unresolvedRsshubEntries !== 0
    || foloCatalog.coverage.summary.unrecoverableStaleFeeds !== 8) {
  throw new Error(
    "Unexpected Folo catalog coverage: "
    + JSON.stringify({
      summary: foloCatalog.coverage.summary,
      unresolvedRsshub: foloCatalog.coverage.unresolvedRsshub,
    }),
  );
}
const generated = channelOnlyGeneratedSql(buildSql(
  catalog,
  foloCatalog,
  rsshubTopFeedCatalog,
  sha256(snapshotSource),
  sha256(foloSnapshotSource),
));
const currentSql = fs.readFileSync(referenceCompilerSqlPath, "utf8");
const nextSql = replaceBlock(currentSql, generated);
const nextCoverage = `${JSON.stringify(foloCatalog.coverage, null, 2)}\n`;
const finalPlatformLogoInventory = buildFinalPlatformLogoInventory(
  basePlatformLogoInventory,
  catalog,
  foloCatalog,
  sha256(snapshotSource),
  sha256(foloSnapshotSource),
);
const nextFinalPlatformLogoInventory = `${JSON.stringify(
  finalPlatformLogoInventory,
  null,
  2,
)}\n`;
if (checkOnly) {
  const currentCoverage = fs.existsSync(foloCoveragePath)
    ? fs.readFileSync(foloCoveragePath, "utf8")
    : "";
  const currentFinalPlatformLogoInventory = fs.existsSync(finalPlatformLogoInventoryPath)
    ? fs.readFileSync(finalPlatformLogoInventoryPath, "utf8")
    : "";
  if (currentSql !== nextSql
      || currentCoverage !== nextCoverage
      || currentFinalPlatformLogoInventory !== nextFinalPlatformLogoInventory) {
    console.error(
      "RSSHub/Folo seed output is stale. "
      + "Run node tools/hotspot-folo-rsshub-seed-generator.mjs",
    );
    process.exit(1);
  }
} else {
  fs.writeFileSync(referenceCompilerSqlPath, nextSql);
  fs.writeFileSync(foloCoveragePath, nextCoverage);
  fs.writeFileSync(finalPlatformLogoInventoryPath, nextFinalPlatformLogoInventory);
}
console.log(JSON.stringify({
  checkOnly,
  snapshotHash: sha256(snapshotSource),
  namespaces: catalog.platforms.length,
  routes: catalog.channels.length,
  fixedRoutes: catalog.channels.filter((channel) => channel.followable).length,
  parameterRoutes: catalog.channels.filter((channel) => !channel.followable).length,
  foloRsshubInstances: foloCatalog.rsshubInstances.length,
  foloDirectFeeds: foloCatalog.directChannels.length,
  rsshubTopFeedInstances: rsshubTopFeedCatalog.channels.length,
  rsshubTopFeedCoverage: rsshubTopFeedCatalog.summary,
  foloReplacements: foloCatalog.coverage.summary.replacementMappings,
  foloUnsupportedStaleFeeds: foloCatalog.coverage.summary.unrecoverableStaleFeeds,
  foloLogicallyCoveredEntries: foloCatalog.coverage.summary.logicallyCoveredEntries,
  finalPlatformLogoInventory: {
    platformCount: finalPlatformLogoInventory.platformCount,
    path: finalPlatformLogoInventoryPath,
  },
}, null, 2));
