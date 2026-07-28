import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const defaultInputPath = "/tmp/pip-studio-inspiration-channels.json";
const defaultOutputPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/source-classification.json",
);
const userAgent = "PipStudio-Hotspot-Source-Research/2.0 (+https://pip-studio.local)";

const SOURCE_CATEGORIES = Object.freeze([
  ["news", "新闻资讯"],
  ["technology", "科技互联网"],
  ["programming", "编程开发"],
  ["ai", "人工智能"],
  ["security", "网络安全"],
  ["finance", "财经投资"],
  ["business", "创业商业"],
  ["education", "教育学术"],
  ["science", "科学研究"],
  ["public", "政府公共"],
  ["society", "社会公共议题"],
  ["international", "国际关系"],
  ["history", "历史文化"],
  ["reading", "阅读写作"],
  ["comic", "漫画"],
  ["anime", "动漫"],
  ["game", "游戏"],
  ["sport", "体育赛事"],
  ["film_tv", "影视剧集"],
  ["music", "音乐"],
  ["podcast", "播客"],
  ["video", "视频创作"],
  ["photo", "摄影图片"],
  ["design", "设计创意"],
  ["fashion", "时尚美妆"],
  ["mobility", "交通出行"],
  ["travel", "旅游户外"],
  ["food", "美食烹饪"],
  ["home", "家居生活"],
  ["health", "健康医疗"],
  ["parenting", "育儿家庭"],
  ["consumer", "电商消费"],
  ["social", "社交社区"],
  ["blog", "个人博客"],
  ["general", "综合资讯"],
  ["pending_review", "待核验"],
]);

const CATEGORY_RULES = Object.freeze({
  news: /新闻|资讯|报道|快讯|报纸|通讯社|时事|媒体平台|\b(?:breaking news|newspaper|newsroom|journalism|press release|daily news|news media)\b/iu,
  technology: /科技|互联网|数码|硬件|软件产品|云计算|手机|电脑|芯片|机器人|\b(?:technology|digital media|gadgets?|hardware|software products?|cloud computing|internet industry|semiconductors?)\b/iu,
  programming: /开发者|编程|源代码|开源项目|程序员|软件开发|前端开发|后端开发|数据库|运维|代码审计|\b(?:devops|developers?|programming|open source|source code|frontend|backend|software engineering|javascript|typescript|python|golang|rust|kotlin|java)\b/iu,
  ai: /人工智能|机器学习|深度学习|大模型|生成式人工智能|神经网络|\b(?:artificial intelligence|machine learning|deep learning|large language models?|generative ai|neural networks?)\b/iu,
  security: /网络安全|信息安全|漏洞|攻防|渗透测试|恶意软件|威胁情报|反序列化|代码执行|\b(?:cybersecurity|information security|vulnerabilit(?:y|ies)|malware|threat intelligence|penetration testing|ransomware|infosec|cve-\d+)\b/iu,
  finance: /财经|金融|投资|股票|证券|银行|基金|保险|经济|市场行情|\b(?:finance|financial markets?|investment|stock market|banking|mutual funds?|insurance|economy|cryptocurrency|blockchain)\b/iu,
  business: /创业|商业|企业服务|创投|商业管理|市场营销|品牌营销|\b(?:business|startups?|entrepreneurs?|venture capital|business management|marketing|branding)\b/iu,
  education: /教育|课程|教学|学校官网|高校|招生|考试|\b(?:education|schools?|universit(?:y|ies)|colleges?|courses?|students?|teaching|campus)\b/iu,
  science: /科学研究|科研|学术论文|实验室|学术期刊|\b(?:scientific research|research papers?|academic journals?|laborator(?:y|ies)|science news)\b/iu,
  public: /政府|政务|公共服务|部委|委员会|管理局|公告公示|政府网站|\b(?:government|public service|ministry|municipalit(?:y|ies)|public authority|official notices?)\b/iu,
  society: /社会议题|公共议题|人文社科|宗教|哲学|法律|法院|人权|\b(?:social issues?|humanities|philosophy|religion|legal affairs?|human rights)\b/iu,
  international: /国际关系|外交|地缘政治|世界事务|\b(?:international relations?|diplomacy|geopolitics|world affairs|foreign policy)\b/iu,
  history: /历史文化|历史学|考古|传统文化|博物馆|文物|\b(?:archaeology|cultural heritage|museums?|historical research)\b/iu,
  reading: /图书|书评|文学|小说|诗歌|创意写作|出版|读书|\b(?:book reviews?|literature|novels?|poetry|creative writing|publishing|reading)\b/iu,
  comic: /漫画|漫畫|韩漫|韓漫|日漫|国漫|國漫|A漫|漫画家|漫畫家|漫画作品|漫畫作品|\b(?:manga|comics?|graphic novels?)\b/iu,
  anime: /动漫|动画|番剧|二次元|\b(?:anime|animation|otaku)\b/iu,
  game: /电子游戏|网络游戏|手机游戏|电竞|主机游戏|游戏玩家|\b(?:video games?|gaming|esports?|game consoles?|gamers?)\b/iu,
  sport: /体育|足球|篮球|网球|棒球|赛车|体育赛事|\b(?:sports?|football|soccer|basketball|tennis|baseball|motor racing|sports league)\b/iu,
  film_tv: /电影|电视剧|综艺|影视|演员|剧集|\b(?:cinema|movies?|films?|television|tv series|actors?|streaming shows?)\b/iu,
  music: /音乐|歌曲|音乐专辑|唱片|乐队|演唱会|\b(?:music|songs?|music albums?|bands?|concerts?|record labels?)\b/iu,
  podcast: /播客|音频节目|播音|电台|\b(?:podcasts?|audio shows?|radio stations?)\b/iu,
  video: /短视频|网络视频|热门视频|视频榜|视频排行|视频主榜|视频创作|视频网站|视频社区|视频平台|视频弹幕|弹幕视频|直播|直播平台|\b(?:short videos?|popular videos?|video rankings?|video creators?|video websites?|video communities|video platforms?|livestreaming|live streams?)\b/iu,
  photo: /摄影|照片|图片库|图像素材|相机|\b(?:photography|photos?|image libraries|cameras?|photographers?)\b/iu,
  design: /平面设计|视觉设计|交互设计|用户体验|插画|设计创意|\b(?:graphic design|visual design|interaction design|user experience|illustration|creative design)\b/iu,
  fashion: /时尚|美妆|美容|穿搭|\b(?:fashion|beauty|cosmetics|personal style|clothing)\b/iu,
  mobility: /汽车|车型|摩托车|铁路|航空|机场|公共交通|交通出行|汽车媒体|\b(?:automotive|automobiles?|motorcycles?|vehicles?|railways?|aviation|airports?|public transport|transportation|mobility)\b/iu,
  travel: /旅游|旅行|户外|目的地|酒店|景点|\b(?:travel|tourism|outdoors?|destinations?|hotels?|attractions?)\b/iu,
  food: /美食|食谱|烹饪|餐厅|餐饮|\b(?:food|recipes?|cooking|restaurants?|cuisine|baking)\b/iu,
  home: /家居|家装|装修|室内设计|园艺|家庭生活|\b(?:home improvement|interior design|gardening|household living)\b/iu,
  health: /健康|医疗|医院|医生|疾病|营养|健身|心理健康|\b(?:health|medical|hospitals?|doctors?|diseases?|nutrition|fitness|wellness)\b/iu,
  parenting: /育儿|亲子|儿童|母婴|家庭教育|\b(?:parenting|children|family education|babies|maternity)\b/iu,
  consumer: /电商|购物|消费|优惠|商品零售|电子商务|\b(?:ecommerce|shopping|consumer products?|retail|deals?|coupons?)\b/iu,
  social: /社交|社区|论坛|讨论区|用户动态|\b(?:social networks?|online communities|forums?|discussion boards?|user feeds?)\b/iu,
  blog: /博客|作者专栏|\b(?:blogs?|author columns?)\b/iu,
  general: /通用信息平台|综合资讯|综合信息|综合内容|综合门户|\b(?:general information|general news|general interest|comprehensive news|news aggregators?)\b/iu,
});

const PRODUCT_OVERRIDES = Object.freeze([
  {
    platformKey: "qq-news",
    pattern: /\/qq\/kg(?:\/|$)|全民K歌|kg\.qq\.com/iu,
    canonicalPlatformKey: "qq-karaoke",
    canonicalPlatformName: "全民K歌",
    categoryKeys: ["music"],
  },
  {
    platformKey: "qq-news",
    pattern: /\/qq\/weread(?:\/|$)|微信读书|weread\.qq\.com/iu,
    canonicalPlatformKey: "weread",
    canonicalPlatformName: "微信读书",
    categoryKeys: ["reading"],
  },
  {
    platformKey: "qq-news",
    pattern: /\/qq\/ac(?:\/|$)|腾讯动漫|ac\.qq\.com/iu,
    canonicalPlatformKey: "tencent-comic",
    canonicalPlatformName: "腾讯动漫",
    categoryKeys: ["comic"],
  },
  {
    platformKey: "qq-news",
    pattern: /\/qq\/lol(?:\/|$)|英雄联盟|lol\.qq\.com/iu,
    canonicalPlatformKey: "league-of-legends",
    canonicalPlatformName: "英雄联盟",
    categoryKeys: ["game"],
  },
  {
    platformKey: "qq-news",
    pattern: /\/qq\/cfhd(?:\/|$)|穿越火线|cfhd\.cf\.qq\.com/iu,
    canonicalPlatformKey: "cfhd",
    canonicalPlatformName: "穿越火线",
    categoryKeys: ["game"],
  },
  {
    platformKey: "qq-news",
    pattern: /\/qq\/fact(?:\/|$)|腾讯较真|fact\.qq\.com/iu,
    canonicalPlatformKey: "tencent-fact",
    canonicalPlatformName: "腾讯较真",
    categoryKeys: ["news"],
  },
  {
    platformKey: "qq-news",
    pattern: /\/qq\/pd(?:\/|$)|腾讯频道|pd\.qq\.com/iu,
    canonicalPlatformKey: "qq-channel",
    canonicalPlatformName: "腾讯频道",
    categoryKeys: ["social"],
  },
]);

const PLATFORM_CATEGORY_OVERRIDES = new Map([
  ["18comic", {
    categoryKeys: ["comic"],
    reason: "联网检索结果明确将该平台描述为漫画阅读平台",
    evidenceUrl: "https://www.0767.hk/about.html",
  }],
  ["toutiao", {
    categoryKeys: ["news"],
    reason: "官方产品定位为综合新闻资讯与信息分发平台",
    evidenceUrl: "https://www.toutiao.com/",
  }],
  ["qq-news", {
    categoryKeys: ["news"],
    reason: "官方页面明确以新闻信息和媒体资讯为核心",
    evidenceUrl: "https://news.qq.com/",
  }],
]);

const CHANNEL_CATEGORY_OVERRIDES = new Map([
  ["36kr-hot-ranking", [["business", "finance"], "36氪热榜聚焦创业、公司与资本市场内容"]],
  ["51cto-recommend", [["programming", "technology"], "51CTO 推荐榜聚焦开发者与信息技术内容"]],
  ["iqiyi-hot-ranklist", [["film_tv"], "爱奇艺热播榜是影视剧集播放榜"]],
  ["baidu-hot-search", [["general"], "百度实时热榜反映全网综合搜索热点"]],
  ["catalog-hot-baidu-tv-ranking-a9564fa95294", [["film_tv"], "百度电视剧榜是电视剧排行"]],
  ["tieba-hot", [["social"], "百度贴吧热议来自论坛社区讨论"]],
  ["bilibili-hot", [["video"], "哔哩哔哩热门页是全站视频内容榜"]],
  ["bilibili-ranking", [["video"], "哔哩哔哩全站排行榜按视频内容排名"]],
  ["bilibili-hot-search", [["video"], "哔哩哔哩热搜反映站内视频内容搜索趋势"]],
  ["cls-hot", [["finance", "news"], "财联社热门文章聚焦财经金融新闻"]],
  ["chongbuluo-hot", [["technology"], "虫部落最热内容聚焦搜索工具与互联网技术"]],
  ["douyin-hot", [["video", "social"], "抖音热榜来自短视频与内容社区"]],
  ["douban-movie-chart", [["film_tv"], "豆瓣电影新片榜是电影榜单"]],
  ["douban-hot-movies", [["film_tv"], "豆瓣实时热门电影是电影榜单"]],
  ["douban-group-curated", [["social"], "豆瓣小组讨论精选来自社区讨论"]],
  ["ifeng-hot", [["news"], "凤凰网热点资讯是综合新闻资讯榜"]],
  ["guokr-hot", [["science"], "果壳热门文章聚焦科学传播"]],
  ["hupu-hot-posts", [["sport", "social"], "虎扑热帖以体育社区讨论为主"]],
  ["wallstreetcn-hot", [["finance", "news"], "华尔街见闻最热文章聚焦财经市场新闻"]],
  ["jianshu-hot", [["reading"], "简书热门推荐以文章阅读与写作为主"]],
  ["toutiao-hot", [["news"], "今日头条热榜是综合新闻资讯与信息热点榜"]],
  ["coolapk-hot", [["technology", "social"], "酷安今日最热来自数码科技社区"]],
  ["quark-hot", [["general"], "夸克今日热点是综合信息热点"]],
  ["kuaishou-hot", [["video", "social"], "快手热榜来自短视频与内容社区"]],
  ["nowcoder-hot", [["programming", "education"], "牛客热搜聚焦程序员学习、求职与技术讨论"]],
  ["nowcoder-hot-subjects", [["programming", "education"], "牛客热议话题聚焦程序员学习、求职与技术讨论"]],
  ["thepaper-hot", [["news"], "澎湃新闻热榜是新闻资讯榜"]],
  ["catalog-hot-autohome-video-ranking-466a1d3b40c6", [["mobility"], "汽车之家视频榜聚焦汽车内容"]],
  ["catalog-hot-autohome-article-ranking-4f994b05a67f", [["mobility"], "汽车之家文章榜聚焦汽车内容"]],
  ["woshipm-hot", [["business", "technology"], "人人都是产品经理日榜聚焦产品、运营与互联网业务"]],
  ["sspai-hot", [["technology"], "少数派热门文章聚焦数字产品与科技生活"]],
  ["smzdm-hot", [["consumer"], "什么值得买今日热门聚焦消费决策与商品优惠"]],
  ["dgtle-hot", [["technology"], "数字尾巴热门文章聚焦数码科技"]],
  ["newsmth-hot", [["social"], "水木社区热门话题来自论坛社区讨论"]],
  ["qqvideo-hot-search", [["film_tv"], "腾讯视频电视剧热搜榜是电视剧榜单"]],
  ["qq-news-hot", [["news"], "腾讯新闻热点榜是综合新闻资讯榜"]],
  ["netease-news-hot", [["news"], "网易新闻热点榜是综合新闻资讯榜"]],
  ["netease-music-new-songs", [["music"], "网易云音乐新歌榜是音乐榜单"]],
  ["weibo-hot", [["social"], "微博实时热搜来自社交媒体公共讨论"]],
  ["weread-rising", [["reading"], "微信读书飙升榜是图书阅读榜单"]],
  ["juejin-hot", [["programming"], "稀土掘金热门文章聚焦开发者技术内容"]],
  ["juejin-weekly-trending", [["programming"], "稀土掘金本周最热聚焦开发者技术内容"]],
  ["sina-hot", [["news"], "新浪热榜是综合新闻资讯榜"]],
  ["sina-news-ranking", [["news"], "新浪新闻总排行是新闻资讯榜"]],
  ["xueqiu-hot-stock", [["finance"], "雪球热门股票聚焦证券投资"]],
  ["xueqiu-hot-posts", [["finance", "social"], "雪球热帖来自投资社区讨论"]],
  ["catalog-hot-xueqiu-market-hk-9ab56bc06df3", [["finance"], "雪球港股榜聚焦证券投资"]],
  ["catalog-hot-xueqiu-market-shb-bafb8502378d", [["finance"], "雪球沪市 B 股榜聚焦证券投资"]],
  ["catalog-hot-xueqiu-market-szb-0b92a5228ff2", [["finance"], "雪球深市 B 股榜聚焦证券投资"]],
  ["catalog-hot-xueqiu-market-sha-4ea17e246ee2", [["finance"], "雪球沪市 A 股榜聚焦证券投资"]],
  ["catalog-hot-xueqiu-market-sza-c6a92bfe0962", [["finance"], "雪球深市 A 股榜聚焦证券投资"]],
  ["catalog-hot-xueqiu-market-us-8d6bd61bd2aa", [["finance"], "雪球美股榜聚焦证券投资"]],
  ["catalog-hot-xueqiu-market-cyb-19d20d0b5b2b", [["finance"], "雪球创业板榜聚焦证券投资"]],
  ["zhihu-hot", [["social"], "知乎热榜来自知识问答社区讨论"]],
  ["acfun-ranking", [["video"], "AcFun 综合日榜是站内视频内容榜"]],
  ["csdn-hot", [["programming"], "CSDN 热榜聚焦软件开发与程序员内容"]],
  ["github-trending", [["programming"], "GitHub Trending 是开源代码仓库趋势榜"]],
  ["hacker-news", [["technology", "programming"], "Hacker News 头版聚焦科技与开发者内容"]],
  ["hellogithub-ranking", [["programming"], "HelloGitHub 精选仓库聚焦开源项目"]],
  ["ithome-hot", [["technology"], "IT之家热榜聚焦科技与数码资讯"]],
  ["catalog-hot-kugou-music-ranking-c65999f15c7e", [["music"], "酷狗音乐榜是音乐内容榜"]],
  ["linuxdo-hot-feed", [["programming", "social"], "LINUX DO 热门话题来自开发者社区"]],
  ["nga-hot", [["social", "game"], "NGA 论坛热帖来自以游戏为核心的社区讨论"]],
  ["producthunt-hot-feed", [["business", "technology"], "Product Hunt 热门产品聚焦科技产品与创业项目"]],
]);

const REFERENCE_PROJECT_CATEGORY_RULES = Object.freeze([
  {
    pattern: /cybersecurityrss|chinese-security-rss|security[-_ ]?rss/iu,
    categoryKey: "security",
    reason: "专项网络安全来源目录",
  },
  {
    pattern: /web-dev-feeds|frontend|bestblogs|awesome[-_ ]?dev/iu,
    categoryKey: "programming",
    reason: "专项开发者来源目录",
  },
  {
    pattern: /chainfeeds|rssaggregatorforweb3/iu,
    categoryKey: "finance",
    reason: "专项区块链与 Web3 来源目录",
  },
  {
    pattern: /chinese[-_ ]?podcasts|germantechpodcasts/iu,
    categoryKey: "podcast",
    reason: "专项播客来源目录",
  },
]);

function text(value) {
  return String(value ?? "").trim();
}

function list(value) {
  return Array.isArray(value) ? value.map(text).filter(Boolean) : [];
}

function argValue(name, fallback) {
  const index = process.argv.indexOf(name);
  return index >= 0 && process.argv[index + 1] ? process.argv[index + 1] : fallback;
}

function validUrl(value) {
  try {
    const parsed = new URL(text(value));
    if (!["http:", "https:"].includes(parsed.protocol)) {
      return "";
    }
    parsed.hash = "";
    return parsed.toString();
  } catch {
    return "";
  }
}

function hostname(value) {
  try {
    return new URL(text(value)).hostname.replace(/^www\./iu, "").toLowerCase();
  } catch {
    return "";
  }
}

function decodeHtml(value) {
  return text(value)
    .replaceAll("&amp;", "&")
    .replaceAll("&quot;", '"')
    .replaceAll("&#x27;", "'")
    .replaceAll("&#39;", "'")
    .replaceAll("&lt;", "<")
    .replaceAll("&gt;", ">")
    .replace(/<[^>]+>/gu, " ")
    .replace(/\s+/gu, " ")
    .trim();
}

function normalizeText(value) {
  return decodeHtml(value)
    .replace(/\s+/gu, " ")
    .slice(0, 6000);
}

function classificationMetadata(value) {
  return text(value)
    .split(/\r?\n/gu)
    .map(normalizeText)
    .filter((line) => {
      const segments = line.split(/[,，]/gu).map(text).filter(Boolean);
      return segments.length < 8
        || segments.reduce((sum, segment) => sum + segment.length, 0) / segments.length > 24;
    })
    .join("\n")
    .slice(0, 6000);
}

function metadataFromHtml(html) {
  const source = text(html);
  const values = [];
  const title = source.match(/<title[^>]*>([\s\S]*?)<\/title>/iu)?.[1];
  if (title) {
    values.push(normalizeText(title));
  }
  for (const match of source.matchAll(
    /<meta[^>]+(?:name|property)=["'](?:description|og:description|twitter:description)["'][^>]+content=["']([^"']*)["'][^>]*>/giu,
  )) {
    values.push(normalizeText(match[1]));
  }
  for (const match of source.matchAll(
    /<meta[^>]+content=["']([^"']*)["'][^>]+(?:name|property)=["'](?:description|og:description|twitter:description)["'][^>]*>/giu,
  )) {
    values.push(normalizeText(match[1]));
  }
  for (const match of source.matchAll(
    /<(?:category|dc:subject|media:category)\b[^>]*>([\s\S]*?)<\/(?:category|dc:subject|media:category)>/giu,
  )) {
    values.push(normalizeText(match[1]));
  }
  for (const match of source.matchAll(
    /<(?:item|entry)\b[\s\S]*?<(?:title|description)\b[^>]*>([\s\S]*?)<\/(?:title|description)>/giu,
  )) {
    values.push(normalizeText(match[1]));
  }
  return [...new Set(values.filter(Boolean))].join("\n").slice(0, 9000);
}

function ddgResults(html) {
  const results = [];
  const pattern = /<a[^>]+class=["'][^"']*result__a[^"']*["'][^>]+href=["']([^"']+)["'][^>]*>([\s\S]*?)<\/a>/giu;
  for (const match of html.matchAll(pattern)) {
    let url = decodeHtml(match[1]);
    try {
      if (url.startsWith("//duckduckgo.com/l/?uddg=")) {
        url = decodeURIComponent(new URL(`https:${url}`).searchParams.get("uddg") || "");
      }
    } catch {
      url = "";
    }
    if (!validUrl(url)) {
      continue;
    }
    const title = normalizeText(match[2]);
    const after = html.slice((match.index || 0) + match[0].length, (match.index || 0) + match[0].length + 1600);
    const snippet = normalizeText(after.match(/class=["'][^"']*result__snippet[^"']*["'][^>]*>([\s\S]*?)<\/(?:a|div)>/iu)?.[1] || "");
    results.push({ url: validUrl(url), title, snippet });
    if (results.length >= 8) {
      break;
    }
  }
  return results;
}

async function fetchText(url, timeoutMs = 12000) {
  const controller = new AbortController();
  const timer = setTimeout(() => controller.abort(), timeoutMs);
  try {
    const response = await fetch(url, {
      headers: {
        "User-Agent": userAgent,
        Accept: "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        "Accept-Language": "zh-CN,zh;q=0.9,en;q=0.8",
      },
      redirect: "follow",
      signal: controller.signal,
    });
    const body = await response.text();
    return {
      url: response.url || url,
      status: response.status,
      contentType: response.headers.get("content-type") || "",
      body: body.slice(0, 1_000_000),
    };
  } catch (error) {
    return {
      url,
      status: 0,
      contentType: "",
      body: "",
      error: error?.name === "AbortError" ? "timeout" : text(error?.message || error),
    };
  } finally {
    clearTimeout(timer);
  }
}

async function searchPlatform(platformName, homeUrl) {
  const languageQuery = /[\u4e00-\u9fff]/u.test(platformName)
    ? `${platformName} 官方 关于 平台`
    : `${platformName} official about platform`;
  const url = `https://html.duckduckgo.com/html/?q=${encodeURIComponent(languageQuery)}`;
  const response = await fetchText(url, 15000);
  return {
    query: languageQuery,
    status: response.status,
    results: response.status === 200 ? ddgResults(response.body) : [],
    fallbackUrl: validUrl(homeUrl),
  };
}

function channelCandidates(channel, platform) {
  const config = channel.configJson && typeof channel.configJson === "object"
    ? channel.configJson
    : {};
  return [...new Set([
    channel.sourceUrl,
    channel.homeUrl,
    config.feedUrl,
    config.pageUrl,
    config.apiUrl,
    config.canonicalSourceUrl,
    platform.platformHomeUrl,
  ].map(validUrl).filter(Boolean))].slice(0, 2);
}

function categoryLabel(categoryKey) {
  return SOURCE_CATEGORIES.find(([key]) => key === categoryKey)?.[1] || "待核验";
}

function addRuleEvidence(scores, evidence, source, value, weight) {
  if (!value) {
    return;
  }
  for (const [categoryKey, pattern] of Object.entries(CATEGORY_RULES)) {
    const flags = pattern.flags.includes("g") ? pattern.flags : `${pattern.flags}g`;
    const matches = [...value.matchAll(new RegExp(pattern.source, flags))]
      .map((match) => normalizeText(match[0]))
      .filter(Boolean);
    const uniqueMatches = [...new Set(matches.map((match) => match.toLowerCase()))];
    if (uniqueMatches.length === 0) {
      continue;
    }
    // Repeated SEO keywords do not become stronger evidence merely by repetition.
    const score = weight * Math.min(3, uniqueMatches.length);
    scores.set(categoryKey, (scores.get(categoryKey) || 0) + score);
    evidence.push({
      source,
      categoryKey,
      matchedText: [...new Set(matches)].slice(0, 8),
      matchCount: matches.length,
      uniqueMatchCount: uniqueMatches.length,
      score,
    });
  }
}

function overrideClassification(categoryKeys, reason, evidenceUrl, identity) {
  const keys = [...new Set(categoryKeys)].filter(Boolean);
  const categoryKey = keys[0] || "pending_review";
  return {
    categoryKey,
    categoryKeys: keys.length > 0 ? keys : ["pending_review"],
    categoryName: categoryLabel(categoryKey),
    categoryNames: (keys.length > 0 ? keys : ["pending_review"]).map(categoryLabel),
    confidence: "high",
    scoreByCategory: Object.fromEntries(keys.map((key, index) => [key, 100 - index])),
    evidence: [{
      source: "verified_override",
      categoryKey,
      matchedText: [identity.platformName],
      matchCount: 1,
      score: 100,
      reason,
      url: evidenceUrl || "",
    }],
    evidenceText: {
      channel: "",
      official: reason,
      feed: "",
      search: "",
    },
  };
}

function channelCatalogText(channel) {
  const config = channel.configJson && typeof channel.configJson === "object"
    ? channel.configJson
    : {};
  return normalizeText([
    channel.channelName,
    channel.channelDescription,
    config.sourceName,
    config.route,
    config.routeTemplate,
    ...list(config.sourceCandidates),
  ].join("\n"));
}

function sameUrl(left, right) {
  const leftUrl = validUrl(left);
  const rightUrl = validUrl(right);
  if (!leftUrl || !rightUrl) {
    return false;
  }
  const normalize = (value) => {
    const parsed = new URL(value);
    parsed.search = "";
    parsed.hash = "";
    return parsed.toString().replace(/\/$/u, "");
  };
  return normalize(leftUrl) === normalize(rightUrl);
}

function classifyChannel(platform, channel, platformEvidence, fetched, identity) {
  if (identity.categoryKeys?.length > 0) {
    return overrideClassification(
      identity.categoryKeys,
      identity.categoryReason,
      identity.evidenceUrl,
      identity,
    );
  }
  const channelOverride = CHANNEL_CATEGORY_OVERRIDES.get(channel.channelKey);
  if (channelOverride) {
    const [categoryKeys, reason] = channelOverride;
    return overrideClassification(
      categoryKeys,
      reason,
      validUrl(channel.homeUrl)
        || validUrl(channel.sourceUrl)
        || validUrl(platform.platformHomeUrl),
      {
        ...identity,
        platformName: `${identity.platformName} / ${channel.channelName}`,
      },
    );
  }
  const platformOverride = identity.platformKey === platform.platformKey
    ? PLATFORM_CATEGORY_OVERRIDES.get(identity.platformKey)
    : null;
  if (platformOverride) {
    return overrideClassification(
      platformOverride.categoryKeys,
      platformOverride.reason,
      platformOverride.evidenceUrl,
      identity,
    );
  }

  const channelFetched = fetched.filter(
    (item) => !sameUrl(item.url, platform.platformHomeUrl),
  );
  const feedFetched = channelFetched.filter(
    (item) => /xml|rss|atom|json/iu.test(item.contentType)
      || /<(?:rss|feed|entry|item)\b/iu.test(item.body),
  );
  const channelPageText = normalizeText(channelFetched
    .filter((item) => !feedFetched.includes(item))
    .map((item) => classificationMetadata(item.metadata))
    .join("\n"));
  const platformOfficialText = normalizeText(
    platformEvidence.officialPages
      .map((item) => classificationMetadata(item.metadata))
      .join("\n"),
  );
  const feedText = normalizeText(feedFetched
    .map((item) => classificationMetadata(item.metadata))
    .join("\n"));
  const platformNameNeedle = normalizeText(platform.platformName).toLowerCase();
  const searchText = normalizeText(platformEvidence.searchResults
    .filter((item) => {
      if (platformEvidence.officialHosts.includes(hostname(item.url))) {
        return true;
      }
      if (platformNameNeedle.length < 4) {
        return false;
      }
      return normalizeText(`${item.title} ${item.snippet}`)
        .toLowerCase()
        .includes(platformNameNeedle);
    })
    .map((item) => `${item.title} ${item.snippet}`)
    .join("\n"));
  const catalogText = channelCatalogText(channel);
  const scores = new Map();
  const evidence = [];
  addRuleEvidence(scores, evidence, "feed", feedText, 8);
  addRuleEvidence(scores, evidence, "channel", channelPageText, 8);
  addRuleEvidence(scores, evidence, "catalog", catalogText, 8);

  const referenceProjects = [
    ...list(channel.configJson?.referenceProjects),
    ...list(channel.metaJson?.referenceProjects),
  ];
  for (const rule of REFERENCE_PROJECT_CATEGORY_RULES) {
    const matchedProjects = referenceProjects.filter((project) => rule.pattern.test(project));
    if (matchedProjects.length === 0) {
      continue;
    }
    const score = 14;
    scores.set(rule.categoryKey, (scores.get(rule.categoryKey) || 0) + score);
    evidence.push({
      source: "reference",
      categoryKey: rule.categoryKey,
      matchedText: matchedProjects,
      matchCount: matchedProjects.length,
      score,
      reason: rule.reason,
    });
  }

  let ranked = [...scores.entries()]
    .sort((left, right) => right[1] - left[1] || left[0].localeCompare(right[0]));
  if ((ranked[0]?.[1] || 0) < 8) {
    addRuleEvidence(scores, evidence, "official", platformOfficialText, 2);
    addRuleEvidence(scores, evidence, "search", searchText, 2);
  }
  ranked = [...scores.entries()]
    .sort((left, right) => right[1] - left[1] || left[0].localeCompare(right[0]));
  const top = ranked[0];
  const second = ranked[1];
  const strongChannelEvidence = evidence.some(
    (item) => ["channel", "feed", "catalog", "reference"].includes(item.source)
      && item.categoryKey === top?.[0],
  );
  const corroboratedExternalEvidence = evidence.some(
    (item) => item.source === "official" && item.categoryKey === top?.[0],
  ) && evidence.some(
    (item) => item.source === "search" && item.categoryKey === top?.[0],
  );
  const scoreGap = top?.[1] - (second?.[1] || 0);
  const supported = Boolean(top)
    && (
      (strongChannelEvidence && top[1] >= 8 && scoreGap >= 2)
      || (corroboratedExternalEvidence && top[1] >= 8 && scoreGap >= 2)
    );
  const selectedCategoryKeys = supported ? [top[0]] : [];
  if (supported
      && second
      && second[0] !== "blog"
      && second[1] >= Math.max(10, Math.ceil(top[1] * 0.8))
      && evidence.some((item) => (
        item.categoryKey === second[0]
        && ["channel", "feed", "catalog"].includes(item.source)
      ))) {
    selectedCategoryKeys.push(second[0]);
  }
  const categoryKeys = selectedCategoryKeys.length > 0
    ? selectedCategoryKeys
    : ["pending_review"];
  const categoryKey = categoryKeys[0];
  const confidence = categoryKey === "pending_review"
    ? "low"
    : strongChannelEvidence && top[1] >= 16
      ? "high"
      : "medium";
  return {
    categoryKey,
    categoryKeys,
    categoryName: categoryLabel(categoryKey),
    categoryNames: categoryKeys.map(categoryLabel),
    confidence,
    scoreByCategory: Object.fromEntries(ranked),
    evidence: evidence
      .filter((item) => categoryKeys.includes(item.categoryKey))
      .sort((left, right) => right.score - left.score)
      .slice(0, 16),
    evidenceText: {
      channel: [catalogText, channelPageText].filter(Boolean).join("\n").slice(0, 6000),
      official: platformOfficialText.slice(0, 6000),
      feed: feedText.slice(0, 6000),
      search: searchText.slice(0, 6000),
    },
  };
}

function canonicalIdentity(platform, channel, evidence) {
  const haystack = [
    channel.channelKey,
    channel.channelName,
    channel.sourceUrl,
    channel.homeUrl,
    channel.configJson?.route,
    ...evidence.officialPages.map((item) => item.url),
  ].join("\n");
  const override = PRODUCT_OVERRIDES.find((item) => (
    item.platformKey === platform.platformKey && item.pattern.test(haystack)
  ));
  if (override) {
    return {
      platformKey: override.canonicalPlatformKey,
      platformName: override.canonicalPlatformName,
      reason: "official_product_route_or_domain",
      categoryKeys: override.categoryKeys,
      categoryReason: "渠道路由和产品域名指向已联网核验的独立产品",
      evidenceUrl: evidence.officialPages
        .map((item) => item.url)
        .find((url) => override.pattern.test(url)) || "",
    };
  }
  return {
    platformKey: platform.platformKey,
    platformName: platform.platformName,
    reason: "parent_platform_retained",
    categoryKeys: [],
    categoryReason: "",
    evidenceUrl: "",
  };
}

function groupByPlatform(rows) {
  const groups = new Map();
  for (const row of rows) {
    const key = text(row.platformKey);
    if (!groups.has(key)) {
      groups.set(key, {
        platformKey: key,
        platformName: text(row.platformName) || key,
        platformHomeUrl: text(row.platformHomeUrl),
        channels: [],
      });
    }
    groups.get(key).channels.push(row);
  }
  return [...groups.values()].sort((left, right) => left.platformKey.localeCompare(right.platformKey));
}

function aggregatePlatform(platform, channels) {
  const categoryMap = new Map();
  for (const channel of channels) {
    const category = channel.classification;
    if (!category || category.categoryKey === "pending_review") {
      continue;
    }
    const weight = category.confidence === "high" ? 3 : 2;
    for (const categoryKey of list(category.categoryKeys || [category.categoryKey])) {
      categoryMap.set(categoryKey, (categoryMap.get(categoryKey) || 0) + weight);
    }
  }
  const ranked = [...categoryMap.entries()]
    .sort((left, right) => right[1] - left[1] || left[0].localeCompare(right[0]));
  const categories = ranked.length > 0 ? ranked.slice(0, 5).map(([key]) => key) : ["pending_review"];
  return {
    platformKey: platform.platformKey,
    platformName: platform.platformName,
    categoryKeys: categories,
    categoryNames: categories.map((key) => SOURCE_CATEGORIES.find(([item]) => item === key)?.[1] || "待核验"),
    confidence: ranked.length > 0 && channels.some((item) => item.classification?.confidence === "high")
      ? "medium"
      : "low",
    evidence: {
      method: "channel_aggregate",
      channelCount: channels.length,
      categoryWeights: Object.fromEntries(ranked),
      categoriesFromChannels: channels
        .filter((item) => item.classification?.categoryKey !== "pending_review")
        .map((item) => ({
          channelId: item.channelId,
          channelKey: item.channelKey,
          categoryKeys: item.classification.categoryKeys,
          confidence: item.classification.confidence,
        }))
        .slice(0, 40),
    },
  };
}

async function boundedMap(items, concurrency, worker) {
  const results = new Array(items.length);
  let cursor = 0;
  async function run() {
    while (true) {
      const index = cursor;
      cursor += 1;
      if (index >= items.length) {
        return;
      }
      results[index] = await worker(items[index], index);
    }
  }
  await Promise.all(Array.from({ length: Math.max(1, concurrency) }, run));
  return results;
}

async function researchPlatform(platform, concurrencyDelayMs) {
  const search = await searchPlatform(platform.platformName, platform.platformHomeUrl);
  const knownUrls = [...new Set([
    validUrl(platform.platformHomeUrl),
    ...platform.channels.flatMap((channel) => channelCandidates(channel, platform)),
  ].filter(Boolean))];
  const knownHosts = [...new Set(knownUrls.map(hostname).filter(Boolean))];
  const matchingSearchUrls = search.results
    .map((item) => item.url)
    .filter((url) => knownHosts.includes(hostname(url)));
  const officialUrls = [...new Set([
    ...knownUrls,
    ...matchingSearchUrls,
    ...(knownUrls.length === 0 ? search.results.slice(0, 1).map((item) => item.url) : []),
  ])].slice(0, 2);
  const officialPages = [];
  for (const url of officialUrls) {
    const response = await fetchText(url, 10000);
      officialPages.push({
        url: response.url,
        status: response.status,
        contentType: response.contentType,
        metadata: metadataFromHtml(response.body).slice(0, 3000),
        error: response.error || "",
    });
    if (concurrencyDelayMs > 0) {
      await new Promise((resolve) => setTimeout(resolve, concurrencyDelayMs));
    }
  }
  return {
    query: search.query,
    searchResults: search.results,
    officialHosts: [...new Set(officialPages.map((item) => hostname(item.url)).filter(Boolean))],
    officialPages,
  };
}

async function main() {
  const inputPath = argValue("--input", defaultInputPath);
  const outputPath = argValue("--output", defaultOutputPath);
  const concurrency = Number(argValue("--concurrency", "12"));
  const limit = Number(argValue("--limit", "0"));
  const delay = Number(argValue("--delay-ms", "80"));
  if (!fs.existsSync(inputPath)) {
    throw new Error(`Research input not found: ${inputPath}`);
  }
  const rows = JSON.parse(fs.readFileSync(inputPath, "utf8"));
  const platforms = groupByPlatform(rows);
  const limitedPlatforms = limit > 0 ? platforms.slice(0, limit) : platforms;
  const existing = fs.existsSync(outputPath) ? JSON.parse(fs.readFileSync(outputPath, "utf8")) : null;
  const existingPlatforms = new Map((existing?.platforms || []).map((item) => [item.platformKey, item]));
  const existingChannels = new Map((existing?.channels || []).map((item) => [String(item.channelId), item]));

  const platformResults = await boundedMap(limitedPlatforms, concurrency, async (platform, index) => {
    const cached = existingPlatforms.get(platform.platformKey);
    const evidence = cached?.evidence || await researchPlatform(platform, delay);
    const channelResults = [];
    for (const channel of platform.channels) {
      const cachedChannel = existingChannels.get(String(channel.channelId));
      if (cachedChannel?.classification) {
        const fetched = Array.isArray(cachedChannel.fetched) ? cachedChannel.fetched : [];
        const identity = canonicalIdentity(platform, channel, evidence);
        const classification = classifyChannel(platform, channel, evidence, fetched, identity);
        channelResults.push({
          ...cachedChannel,
          sourcePlatformKey: platform.platformKey,
          sourcePlatformName: platform.platformName,
          canonicalPlatformKey: identity.platformKey,
          canonicalPlatformName: identity.platformName,
          identityReason: identity.reason,
          channelKey: channel.channelKey,
          channelName: channel.channelName,
          sourceKind: channel.sourceKind,
          sourceUrl: channel.sourceUrl,
          inventoryKey: text(
            channel.configJson?.inventoryKey || channel.metaJson?.validationInventoryKey,
          ),
          inventoryKeys: list(
            channel.configJson?.inventoryKeys || channel.metaJson?.validationInventoryKeys,
          ),
          classification,
          fetched,
        });
        continue;
      }
      const fetched = [];
      for (const url of channelCandidates(channel, platform)) {
        const response = await fetchText(url, 10000);
        fetched.push({
          url: response.url,
          status: response.status,
          contentType: response.contentType,
          metadata: metadataFromHtml(response.body).slice(0, 2400),
          error: response.error || "",
        });
        if (delay > 0) {
          await new Promise((resolve) => setTimeout(resolve, delay));
        }
      }
      const identity = canonicalIdentity(platform, channel, evidence);
      const classification = classifyChannel(platform, channel, evidence, fetched, identity);
      channelResults.push({
        channelId: channel.channelId,
        sourcePlatformKey: platform.platformKey,
        sourcePlatformName: platform.platformName,
        canonicalPlatformKey: identity.platformKey,
        canonicalPlatformName: identity.platformName,
        identityReason: identity.reason,
        channelKey: channel.channelKey,
        channelName: channel.channelName,
        sourceKind: channel.sourceKind,
        sourceUrl: channel.sourceUrl,
        inventoryKey: text(
          channel.configJson?.inventoryKey || channel.metaJson?.validationInventoryKey,
        ),
        inventoryKeys: list(
          channel.configJson?.inventoryKeys || channel.metaJson?.validationInventoryKeys,
        ),
        classification,
        fetched,
      });
    }
    const aggregate = aggregatePlatform(platform, channelResults);
    const result = {
      ...platform,
      canonicalPlatformKey: platform.platformKey,
      canonicalPlatformName: platform.platformName,
      evidence,
      aggregate,
    };
    console.error(`[source-research] ${index + 1}/${limitedPlatforms.length} ${platform.platformKey}`);
    return { result, channelResults };
  });

  const allChannels = platformResults.flatMap((item) => item.channelResults);
  const allPlatforms = platformResults.map((item) => item.result);
  const catalog = {
    schemaVersion: "hotspot-source-classification-v2",
    classifierVersion: "channel-first-evidence-v3",
    generatedAt: new Date().toISOString(),
    inputPath,
    platformCount: allPlatforms.length,
    channelCount: allChannels.length,
    categoryDefinitions: SOURCE_CATEGORIES.map(([key, label]) => ({ key, label })),
    reviewRequiredChannelCount: allChannels.filter(
      (item) => item.classification?.categoryKey === "pending_review",
    ).length,
    reviewRequiredPlatformCount: allPlatforms.filter(
      (item) => item.aggregate?.categoryKeys?.includes("pending_review"),
    ).length,
    methodology: {
      classificationOrder: [
        "verified_product_override",
        "feed_and_channel_content",
        "channel_catalog_semantics",
        "specialized_reference_project",
        "official_platform_page_fallback",
        "relevant_search_result_fallback",
        "pending_review",
      ],
      platformAggregation: "channel_first_weighted_aggregate",
      principles: [
        "渠道先分类，平台只聚合同平台渠道分类",
        "漫画、动漫和游戏分开",
        "官方平台页不得污染已拆分的子产品渠道",
        "HTML meta keywords 不作为分类证据",
        "平台名称、域名和重复 SEO 关键词不能单独形成分类结论",
        "没有足够证据时保留待核验，不按名称强行猜测",
      ],
    },
    platforms: allPlatforms,
    channels: allChannels,
  };
  fs.mkdirSync(path.dirname(outputPath), { recursive: true });
  fs.writeFileSync(outputPath, `${JSON.stringify(catalog, null, 2)}\n`);
  console.log(JSON.stringify({
    outputPath,
    platformCount: catalog.platformCount,
    channelCount: catalog.channelCount,
    reviewRequiredChannelCount: catalog.reviewRequiredChannelCount,
    reviewRequiredPlatformCount: catalog.reviewRequiredPlatformCount,
  }, null, 2));
}

main().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
