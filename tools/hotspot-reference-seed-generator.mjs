import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const workbookPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/V1.2.1平台热榜与RSS渠道梳理.xlsx",
);
const verificationRoot = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/verification",
);
const referenceCompilerSqlPath = path.join(
  rootDir,
  "tools/data/hotspot-channel-reference-compiler.sql",
);
const sourceClassificationPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/source-classification.json",
);
const platformLogoInventoryPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/platform-logo-inventory.json",
);
const rssBridgeParameterCatalogPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/rss-bridge-parameters.snapshot.json",
);
const logoReferenceCatalogPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/folo-channel-catalog.snapshot.json",
);
const beginMarker = "-- BEGIN GENERATED HOTSPOT REFERENCE CATALOG";
const endMarker = "-- END GENERATED HOTSPOT REFERENCE CATALOG";
const checkOnly = process.argv.includes("--check");
const exportPlatformLogoInventory = process.argv.includes("--export-platform-logo-inventory");

const PLATFORM_ID_BASE = 1_102_000_000_000_000n;
const CHANNEL_ID_BASE = 1_103_000_000_000_000n;
const SOURCE_INDUSTRY_ID_BASE = 1_101_500_000_000_000n;
const SOURCE_RELATION_ID_BASE = 1_104_500_000_000_000n;
const ID_RANGE = 900_000_000_000n;
const MAX_CHANNEL_KEY_LENGTH = 128;
const EXPECTED_PLATFORM_COUNT = 7_491;
const EXPECTED_HOTLIST_COUNT = 150;
const EXPECTED_RSS_COUNT = 10_820;
const EXPECTED_INVENTORY_COUNT = EXPECTED_HOTLIST_COUNT + EXPECTED_RSS_COUNT;
const XUEQIU_HOTLIST_INVENTORY_KEYS = new Set([
  "HOTLIST:xueqiu:hot-posts",
]);
const XUEQIU_HOTLIST_POLICY_VERSION = "xueqiu-curated-hotlists-v2";

// 部分热榜型 RSS 的运行时记录和固定 RSS 目录记录无法仅靠 URL 或路由自动判定同源。
// 这些关系必须显式登记，生成阶段合并为一条渠道，并保留全部输入库存证据。
const EXPLICIT_CHANNEL_EQUIVALENCE_GROUPS = [
  [
    "HOTLIST:xueqiu:hot-posts",
    "RSS:xueqiu:/xueqiu/hots",
    "RSS:xueqiu:url:xueqiu.com/hots/topic/rss",
  ],
];

const RSSHUB_ROUTE_ALIASES = new Map([
  [
    "/bilibili/user/dynamic/:uid",
    "/bilibili/user/dynamic/:uid/:routeParams?",
  ],
]);

// 平台主页必须指向平台自身，不能被 RSSHub、AnyFeeder 等采集基础设施污染。
const PLATFORM_HOME_URL_OVERRIDES = new Map([
  ["guokr", "https://www.guokr.com/"],
  ["huxiu", "https://www.huxiu.com/"],
  ["jianshu", "https://www.jianshu.com/"],
  ["linuxdo", "https://linux.do/"],
  ["rsshub", "https://docs.rsshub.app/"],
  ["sina", "https://www.sina.com.cn/"],
  ["test", "https://docs.rsshub.app/"],
  ["v2ex", "https://www.v2ex.com/"],
]);

const INFRASTRUCTURE_HOST_SUFFIXES = [
  "anyfeeder.com",
  "feedburner.com",
  "rsshub.app",
  "rsshub.bestblogs.dev",
  "rsshub.zhengjim.com",
  "rss-bridge.org",
  "xianzhi2rss.xlab.app",
  "linuxdorss.longpink.com",
  "linuxdo.apiok.eu.org",
  "proxy.wavpub.com",
];

function text(value) {
  return String(value ?? "").trim();
}

function list(value) {
  return Array.isArray(value) ? value.map(text).filter(Boolean) : [];
}

function readJson(filePath) {
  return JSON.parse(fs.readFileSync(filePath, "utf8"));
}

function loadSourceClassification() {
  if (!fs.existsSync(sourceClassificationPath)) {
    throw new Error(`Source classification evidence not found: ${sourceClassificationPath}`);
  }
  const catalog = readJson(sourceClassificationPath);
  if (catalog.schemaVersion !== "hotspot-source-classification-v2") {
    throw new Error(`Unsupported source classification evidence: ${catalog.schemaVersion}`);
  }
  const channels = new Map(
    (Array.isArray(catalog.channels) ? catalog.channels : [])
      .map((item) => [String(item.channelId), item]),
  );
  const channelsByInventoryKey = new Map();
  for (const channel of channels.values()) {
    const inventoryKeys = [
      text(channel.inventoryKey),
      ...list(channel.inventoryKeys),
    ].filter(Boolean);
    for (const inventoryKey of inventoryKeys) {
      channelsByInventoryKey.set(inventoryKey, channel);
    }
  }
  if (channels.size === 0) {
    throw new Error("Source classification evidence contains no channel records");
  }
  return {
    ...catalog,
    channels,
    channelsByInventoryKey,
    definitions: new Map(
      (Array.isArray(catalog.categoryDefinitions) ? catalog.categoryDefinitions : [])
        .map((item) => [text(item.key), text(item.label)]),
    ),
  };
}

function platformLogoInventory(platforms, workbookHash) {
  const rows = platforms
    .map((platform) => {
      const homeUrl = text(platform.homeUrl);
      let resolvedHost = "";
      try {
        const url = new URL(homeUrl);
        if (["http:", "https:"].includes(url.protocol)) {
          resolvedHost = url.hostname.toLowerCase().replace(/\.$/u, "");
        }
      } catch {
        resolvedHost = "";
      }
      return {
        platformKey: platform.platformKey,
        platformName: platform.platformName,
        homeUrl,
        resolvedHost,
        sourceUrls: list(platform.sourceUrls),
        logoSourceUrls: list(platform.logoSourceUrls),
      };
    })
    .sort((left, right) => left.platformKey.localeCompare(right.platformKey));
  return {
    schemaVersion: "hotspot-platform-logo-inventory-v2",
    workbookSha256: workbookHash,
    platformCount: rows.length,
    platforms: rows,
  };
}

function readJsonLines(filePath) {
  return fs.readFileSync(filePath, "utf8")
    .split(/\r?\n/u)
    .filter((line) => line.trim())
    .map((line, index) => {
      try {
        return JSON.parse(line);
      } catch (error) {
        throw new Error(`Invalid JSONL at ${filePath}:${index + 1}`, { cause: error });
      }
    });
}

function sha256(value) {
  const source = Buffer.isBuffer(value) ? value : Buffer.from(String(value), "utf8");
  return crypto.createHash("sha256").update(source).digest("hex");
}

function sqlText(value) {
  if (value === null || value === undefined) {
    return "NULL";
  }
  return `'${String(value).replaceAll("'", "''")}'`;
}

function sqlJson(value) {
  return `${sqlText(JSON.stringify(value))}::jsonb`;
}

function booleanSql(value) {
  return value ? "true" : "false";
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

function validHttpUrl(value) {
  const source = text(value);
  if (!/^https?:\/\//iu.test(source)) {
    return "";
  }
  try {
    const parsed = new URL(source);
    parsed.hash = "";
    return parsed.toString();
  } catch {
    return "";
  }
}

function probableHttpUrl(value) {
  const source = text(value);
  const direct = validHttpUrl(source);
  if (direct) {
    return direct;
  }
  if (source.startsWith("/")
      || /\s/u.test(source)
      || !/^(?:[a-z0-9-]+\.)+[a-z]{2,}(?:[/:?#]|$)/iu.test(source)) {
    return "";
  }
  return validHttpUrl(`https://${source}`);
}

function normalizedHost(value) {
  const valid = probableHttpUrl(value);
  if (!valid) {
    return "";
  }
  return new URL(valid).hostname.toLowerCase().replace(/\.$/u, "");
}

function isInfrastructureHost(value) {
  const host = normalizedHost(value);
  return Boolean(host) && (
    INFRASTRUCTURE_HOST_SUFFIXES.some(
      (suffix) => host === suffix || host.endsWith(`.${suffix}`),
    )
    || host.includes("rsshub")
    || host.includes("rss-bridge")
  );
}

function platformHomeUrl(value) {
  const valid = probableHttpUrl(value);
  if (!valid || isInfrastructureHost(valid)) {
    return "";
  }
  const parsed = new URL(valid);
  return `${parsed.protocol}//${parsed.host}/`;
}

function normalizedLookupUrl(value) {
  const valid = probableHttpUrl(value);
  if (!valid) {
    return "";
  }
  const parsed = new URL(valid);
  parsed.hash = "";
  parsed.hostname = parsed.hostname.toLowerCase();
  parsed.pathname = parsed.pathname.replace(/\/+$/u, "") || "/";
  return parsed.toString();
}

function loadLogoReferenceCatalog() {
  if (!fs.existsSync(logoReferenceCatalogPath)) {
    return {
      bySourceUrl: new Map(),
      byTitle: new Map(),
    };
  }
  const catalog = readJson(logoReferenceCatalogPath);
  const entries = Array.isArray(catalog.entries) ? catalog.entries : [];
  const bySourceUrl = new Map();
  const titleGroups = new Map();
  for (const entry of entries) {
    const sourceKey = normalizedLookupUrl(entry?.url);
    if (sourceKey) {
      bySourceUrl.set(sourceKey, entry);
    }
    const titleKey = text(entry?.title).toLocaleLowerCase();
    if (!titleKey) {
      continue;
    }
    if (!titleGroups.has(titleKey)) {
      titleGroups.set(titleKey, []);
    }
    titleGroups.get(titleKey).push(entry);
  }
  return {
    bySourceUrl,
    byTitle: new Map(
      [...titleGroups.entries()]
        .filter(([, group]) => group.length === 1)
        .map(([key, group]) => [key, group[0]]),
    ),
  };
}

function loadRssBridgeParameterCatalog() {
  if (!fs.existsSync(rssBridgeParameterCatalogPath)) {
    throw new Error(`RSS-Bridge parameter catalog not found: ${rssBridgeParameterCatalogPath}`);
  }
  const catalog = readJson(rssBridgeParameterCatalogPath);
  if (catalog.schemaVersion !== "rss-bridge-parameter-catalog-v1") {
    throw new Error(`Unsupported RSS-Bridge parameter catalog: ${catalog.schemaVersion}`);
  }
  if (list(catalog.parseErrors).length > 0) {
    throw new Error(`RSS-Bridge parameter catalog contains parse errors`);
  }
  return catalog;
}

const rssBridgeParameterCatalog = loadRssBridgeParameterCatalog();

function homeUrlFor(record) {
  const candidates = [
    ...list(record.sourceCandidates),
    text(record.sourceUrl),
  ];
  for (const candidate of candidates) {
    const valid = validHttpUrl(candidate);
    if (!valid) {
      continue;
    }
    const parsed = new URL(valid);
    return `${parsed.protocol}//${parsed.host}/`;
  }
  return "";
}

function isTemplate(record) {
  return ["参数模板", "Bridge模板", "Feed目录"].includes(text(record.directoryType));
}

const PARAMETER_HINTS = new Map([
  ["uid", ["用户 ID", "填写目标用户主页地址中的数字 ID，例如 12345678。"]],
  ["userid", ["用户 ID", "填写目标用户主页地址中的用户 ID，例如 12345678。"]],
  ["user_id", ["用户 ID", "填写目标用户主页地址中的用户 ID，例如 12345678。"]],
  ["userId", ["用户 ID", "填写目标用户主页地址中的用户 ID，例如 12345678。"]],
  ["username", ["用户名", "填写目标平台的用户名或账号名，例如 alice。"]],
  ["user", ["用户或账号", "填写目标平台的用户名称、账号名或用户 ID。"]],
  ["account", ["账号", "填写目标平台的账号名称或账号 ID。"]],
  ["handle", ["账号标识", "填写目标平台展示的账号标识，通常不包含 @。"]],
  ["channelid", ["频道 ID", "填写频道主页地址中的频道 ID，例如 UCxxxxxxxx。"]],
  ["channelId", ["频道 ID", "填写频道主页地址中的频道 ID，例如 UCxxxxxxxx。"]],
  ["feedid", ["订阅源 ID", "填写订阅服务提供的 Feed ID，例如 123456。"]],
  ["owner", ["仓库所有者", "填写 GitHub 或 GitLab 用户名/组织名，例如 openai。"]],
  ["repo", ["仓库名", "填写仓库名称，例如 openai-python。"]],
  ["branch", ["分支名", "填写代码仓库分支名称，例如 main。"]],
  ["category", ["分类", "填写平台使用的分类或板块代码；可从目标页面地址或分类列表中复制。"]],
  ["cat", ["分类", "填写平台使用的分类代码或板块名称。"]],
  ["caty", ["分类", "填写平台使用的分类代码或板块名称。"]],
  ["tag", ["标签", "填写目标平台的标签或主题名称，例如 ai。"]],
  ["topic", ["主题", "填写目标平台的主题、话题或栏目名称。"]],
  ["keyword", ["关键词", "填写要订阅或搜索的关键词，例如 人工智能。"]],
  ["keywords", ["关键词", "填写要订阅或搜索的关键词，多个值按平台要求填写。"]],
  ["q", ["搜索关键词", "填写搜索关键词，例如 人工智能。"]],
  ["query", ["查询条件", "填写平台支持的搜索词或查询表达式。"]],
  ["url", ["目标地址", "填写目标页面的完整 URL，包含 https://。"]],
  ["site", ["站点地址", "填写站点域名或站点标识，例如 example.com。"]],
  ["domain", ["域名", "填写目标站点域名，例如 example.com。"]],
  ["path", ["路径", "填写目标页面路径，不包含协议和域名。"]],
  ["slug", ["页面标识", "填写页面 URL 中的 slug 或短标识。"]],
  ["id", ["内容 ID", "填写目标内容地址中的数字或字母 ID。"]],
  ["categoryid", ["分类 ID", "填写平台分类地址中的分类 ID。"]],
  ["tagid", ["标签 ID", "填写平台标签地址中的标签 ID。"]],
  ["topicid", ["主题 ID", "填写平台主题地址中的主题 ID。"]],
  ["date", ["日期", "按平台要求填写日期，例如 2026-07-16。"]],
  ["year", ["年份", "填写四位年份，例如 2026。"]],
  ["from", ["起点", "填写起始地点、起始日期或起始范围，按该平台的格式填写。"]],
  ["to", ["终点", "填写结束地点、结束日期或结束范围，按该平台的格式填写。"]],
  ["country", ["国家或地区", "填写平台使用的国家或地区代码，例如 cn 或 us。"]],
  ["region", ["地区", "填写地区名称或地区代码，例如 beijing。"]],
  ["province", ["省份", "填写省份名称或地区代码，例如 guangdong。"]],
  ["city", ["城市", "填写城市名称或城市代码，例如 shanghai。"]],
  ["language", ["语言", "填写语言代码，例如 zh、en 或 zh-CN。"]],
  ["lang", ["语言", "填写语言代码，例如 zh、en 或 zh-CN。"]],
  ["locale", ["区域语言", "填写区域语言代码，例如 zh-CN 或 en-US。"]],
  ["type", ["类型", "填写该平台要求的类型代码，可从平台分类或地址中复制。"]],
  ["mode", ["模式", "选择或填写平台要求的模式代码。"]],
  ["sort", ["排序方式", "填写平台支持的排序方式，例如 hot、new 或 latest。"]],
  ["sortby", ["排序字段", "填写平台支持的排序字段，例如 date 或 score。"]],
  ["order", ["排序方向", "填写平台支持的排序方向，例如 asc 或 desc。"]],
  ["limit", ["条目数量", "填写希望返回的条目数量，例如 20。"]],
  ["page", ["页码", "填写要读取的页码，例如 1。"]],
  ["pages", ["页数", "填写要读取的页数，例如 1。"]],
  ["count", ["数量", "填写希望返回的条目数量，例如 20。"]],
  ["board", ["板块", "填写论坛或社区的板块代码。"]],
  ["section", ["栏目", "填写站点栏目或频道名称。"]],
  ["channel", ["频道或栏目", "填写目标平台的频道、栏目或板块标识。"]],
  ["feed", ["Feed 类型", "填写该平台支持的 Feed 类型或栏目标识。"]],
  ["theme", ["主题", "填写目标平台的主题或内容分类。"]],
  ["community", ["社区", "填写社区名称或社区标识。"]],
  ["group", ["分组", "填写目标平台的分组名称或分组 ID。"]],
  ["location", ["位置", "填写地点名称、地区代码或地址标识。"]],
  ["author", ["作者", "填写作者名称或作者 ID。"]],
  ["search", ["搜索词", "填写要搜索的关键词或短语。"]],
  ["media", ["媒体类型", "填写平台支持的媒体类型，例如 image、video 或 audio。"]],
  ["image", ["图片选项", "按平台要求填写图片筛选或图片标识。"]],
  ["video", ["视频选项", "按平台要求填写视频筛选或视频标识。"]],
  ["audio", ["音频选项", "按平台要求填写音频筛选或音频标识。"]],
  ["accountid", ["账号 ID", "填写目标账号的唯一 ID，可从账号主页地址或账号资料中找到。"]],
  ["blog", ["博客标识", "填写博客主页地址中的博客名称或唯一标识。"]],
  ["content", ["内容处理方式", "选择订阅内容的提取或展示方式。"]],
  ["contract", ["合约类型", "选择目标服务或产品对应的合约类型。"]],
  ["features", ["专题内容", "选择是否包含专题或深度内容。"]],
  ["frontend", ["访问前端", "选择生成原文链接时使用的站点前端。"]],
  ["full", ["获取全文", "选择是否获取文章全文。"]],
  ["fullarticle", ["获取全文", "选择是否获取文章全文。"]],
  ["gaming", ["游戏内容", "选择是否包含游戏相关内容。"]],
  ["hidedpa", ["隐藏 DPA 内容", "选择是否过滤 DPA 通讯社内容。"]],
  ["hidennplus", ["隐藏付费内容", "选择是否过滤需要订阅的付费内容。"]],
  ["itemlimit", ["返回数量", "填写希望返回的最大条目数量。"]],
  ["listid", ["列表 ID", "填写目标列表页面地址中的列表 ID。"]],
  ["loadcontent", ["加载全文", "选择是否加载文章全文；开启后采集耗时可能增加。"]],
  ["maxprice", ["最高价格", "填写筛选条件允许的最高价格，只填写数字。"]],
  ["minarea", ["最小面积", "填写筛选条件允许的最小面积，只填写数字。"]],
  ["mincomments", ["最少评论数", "填写内容进入订阅结果所需的最少评论数。"]],
  ["minepisodes", ["最少已播集数", "填写内容进入订阅结果所需的最少已播集数。"]],
  ["mintotalepisodes", ["最少总集数", "填写内容进入订阅结果所需的最少总集数。"]],
  ["news", ["新闻内容", "选择是否包含新闻内容。"]],
  ["package", ["软件包标识", "填写目标应用或软件包的唯一标识。"]],
  ["parseissues", ["解析期刊", "选择是否解析期刊或杂志期次。"]],
  ["policereports", ["警情内容", "选择是否包含警情或警方通报。"]],
  ["postcount", ["文章数量", "填写希望返回的文章数量。"]],
  ["power", ["功率档位", "选择目标产品或服务对应的功率档位。"]],
  ["requirebanner", ["仅含横幅图片", "选择是否只保留带自定义横幅图片的内容。"]],
  ["reviews", ["评测内容", "选择是否包含评测内容。"]],
  ["score", ["最低分数", "填写内容进入订阅结果所需的最低分数。"]],
  ["separator", ["内容分隔符", "选择把页面拆分为多条订阅内容时使用的 HTML 元素。"]],
  ["seriesid", ["系列 ID", "填写目标系列页面地址中的系列 ID。"]],
  ["showimages", ["显示图片", "选择是否在订阅内容中显示图片。"]],
  ["sorting", ["排序方式", "选择订阅结果的排序方式。"]],
  ["source", ["来源页面", "填写要转换为订阅源的完整页面地址。"]],
  ["staticlookup", ["内容源", "选择要订阅的固定内容源。"]],
  ["style", ["样式", "选择内容展示或提取样式。"]],
  ["svgasimg", ["SVG 转图片", "选择是否把 SVG 内容转换为普通图片展示。"]],
  ["title", ["标题过滤词", "填写需要匹配或排除的标题关键词。"]],
  ["trailers", ["包含预告片", "选择是否在订阅内容中包含预告片。"]],
  ["urlsuffix", ["地址后缀", "填写目标栏目或页面地址中的路径后缀。"]],
  ["videos", ["视频内容", "选择是否包含视频内容。"]],
  ["c", ["分类或板块代码", "填写目标平台的分类/板块代码，可从目标页面地址中复制。"]],
  ["t", ["主题或内容编号", "填写目标主题、帖子或内容编号。"]],
  ["p", ["页码或分页参数", "按目标平台要求填写页码或分页值，例如 1。"]],
  ["u", ["用户或账号标识", "填写目标平台的用户名称、账号名或用户 ID。"]],
]);

const BRIDGE_PARAMETER_HINTS = new Map([
  ["flashbackbridge:tag:a", ["标签", "打开 Flashback 标签页面，填写地址中的标签名称。"]],
  ["flashbackbridge:search string:s", ["搜索词", "填写要持续订阅的搜索关键词。"]],
  ["githubgistbridge:default:id", ["Gist 内容 ID", "打开目标 GitHub Gist 页面，复制地址中的 Gist 内容 ID。"]],
  ["gitlabissuebridge:global:h", ["GitLab 主机", "填写 GitLab 实例域名，例如 gitlab.com。"]],
  ["gitlabissuebridge:issue comments:i", ["议题编号", "打开目标 GitLab 议题页面，填写地址中的议题编号。"]],
  ["gitlabissuebridge:merge request comments:i", ["合并请求编号", "打开目标 GitLab 合并请求页面，填写地址中的编号。"]],
  ["gitlabissuebridge:epic comments:i", ["Epic 编号", "打开目标 GitLab Epic 页面，填写地址中的编号。"]],
  ["hdwallpapersbridge:default:m", ["最大壁纸数量", "填写希望返回的最大壁纸数量。"]],
  ["hdwallpapersbridge:default:r", ["壁纸分辨率", "填写目标分辨率，例如 HD、1920x1200。"]],
  ["nyaatorrentsbridge:default:f", ["过滤方式", "选择不过滤、排除重制版或仅可信资源。"]],
  ["paruvenduimmobridge:default:lo", ["地区或邮编", "填写法国省份编号或邮政编码，多个值使用逗号分隔。"]],
  ["paruvenduimmobridge:default:pa", ["国家代码", "填写国家代码，例如 FR。"]],
  ["phoronixbridge:default:n", ["返回数量", "填写希望返回的最大文章数量。"]],
  ["redditbridge:global:d", ["排序方式", "选择热门、最新、最高分或相关度排序。"]],
  ["redditbridge:global:t", ["时间范围", "选择全部、年、月、周、日或小时。"]],
]);

const ROUTE_PARAMETER_HINTS = new Map([
  [
    "twitter:/twitter/user/:id/:routeparams?:id",
    [
      "X 账号名",
      "打开目标 X 账号主页，填写地址中 x.com/ 后面的账号名，不要包含 @。",
      "realDonaldTrump",
    ],
  ],
  [
    "wechat:https://wechat2rss.xlab.app/feed/:feedid.xml:feedid",
    [
      "订阅源 ID",
      "打开 WeChat2RSS 的公众号订阅页，从 Feed 地址中复制 /feed/ 和 .xml 之间的 ID。",
      "90c827b8290310a96ef80a13df9dbcc06ab69892",
    ],
  ],
  [
    "wordpress:https://:site.wordpress.com/feed:site",
    [
      "WordPress.com 子域名",
      "打开目标 WordPress.com 站点，填写地址中 .wordpress.com 前面的子域名。",
      "en.blog",
    ],
  ],
]);

const PARAMETER_FALLBACK_TITLES = new Map([
  ["acct", "联邦账号"],
  ["address", "地址"],
  ["alias", "别名"],
  ["all", "是否获取全部"],
  ["anon", "是否显示匿名用户"],
  ["app", "应用"],
  ["appslug", "应用标识"],
  ["area", "地区"],
  ["articletype", "文章类型"],
  ["artifact", "构件 ID"],
  ["atype", "内容分类"],
  ["bank", "银行"],
  ["biz", "公众号 Biz"],
  ["book", "知识库 ID"],
  ["bookname", "图书名称"],
  ["brand", "品牌"],
  ["bureau", "司局"],
  ["cast", "演职人员"],
  ["cate", "分类"],
  ["cdn", "CDN 节点"],
  ["channelnum", "栏目编号"],
  ["chaptercnt", "章节数量"],
  ["citycode", "城市代码"],
  ["code", "代码"],
  ["coltype", "栏目类型"],
  ["column", "栏目"],
  ["communityurl", "社区地址"],
  ["company", "公司或单位"],
  ["countries", "国家或地区"],
  ["countyname", "区县"],
  ["coveronly", "仅获取封面"],
  ["creator", "创作者"],
  ["creators", "创作者标识"],
  ["days", "最近天数"],
  ["department", "部门"],
  ["detail", "详情类型"],
  ["device", "设备 ID"],
  ["disableembed", "禁用嵌入内容"],
  ["distributiongroup", "分发组"],
  ["district", "地区"],
  ["earlyaccess", "包含抢先体验内容"],
  ["edition", "版本"],
  ["email", "邮箱"],
  ["embed", "正文嵌入方式"],
  ["endpoint", "接口地址"],
  ["entityname", "实体名称"],
  ["eventtype", "事件类型"],
  ["explevels", "经验等级"],
  ["feature", "内容类型"],
  ["feeds", "订阅源"],
  ["field", "研究领域"],
  ["filepath", "文件路径"],
  ["filter", "筛选条件"],
  ["folder", "文件夹"],
  ["free", "免费内容"],
  ["freeonly", "仅免费内容"],
  ["fullcontent", "获取全文"],
  ["fulltext", "是否获取全文"],
  ["functionalflag", "视频嵌入方式"],
  ["game", "游戏"],
  ["gender", "性别"],
  ["getall", "获取全部收藏"],
  ["getdescription", "获取全文"],
  ["gids", "分组 ID"],
  ["gname", "分组名称"],
  ["grouping", "分组方式"],
  ["grpno", "艺人 ID"],
  ["grpno2", "商品分类 ID"],
  ["hashtag", "话题标签"],
  ["identifier", "用户标识"],
  ["ids", "筛选 ID"],
  ["iframe", "使用官方播放器"],
  ["img", "图片"],
  ["includeai", "包含 AI 内容"],
  ["includepromoted", "包含推广内容"],
  ["info", "隐藏节目信息"],
  ["infotype", "资讯类型"],
  ["innersharedcontent", "是否包含分享内容"],
  ["interest", "兴趣分类"],
  ["iso", "国家或地区代码"],
  ["issue", "议题编号"],
  ["istop", "仅置顶内容"],
  ["jobtypes", "职位类型"],
  ["journal", "期刊"],
  ["journals", "期刊来源 ID"],
  ["jrn", "期刊 ID"],
  ["k", "统计天数"],
  ["key", "标识"],
  ["kw", "关键词"],
  ["labels", "标签"],
  ["limits", "返回数量"],
  ["login", "登录名"],
  ["magazine", "刊物"],
  ["maincat", "主分类 ID"],
  ["market", "市场代码"],
  ["mediatype", "媒体类型"],
  ["ministry", "部门"],
  ["model", "产品型号"],
  ["mpname", "公众号名称"],
  ["name", "名称"],
  ["nav", "导航栏目"],
  ["ncode", "小说代码"],
  ["needcontent", "获取正文"],
  ["network", "网络"],
  ["node", "栏目 ID"],
  ["num", "细分类别"],
  ["number", "编号"],
  ["onlymedia", "仅媒体内容"],
  ["option", "选项"],
  ["option1", "主筛选项"],
  ["option2", "次筛选项"],
  ["org", "组织名称"],
  ["original", "返回原始数据"],
  ["os", "操作系统"],
  ["pagelimit", "最大抓取页数"],
  ["pagesize", "分页数量"],
  ["parameters", "附加参数"],
  ["params", "附加参数"],
  ["period", "时间范围"],
  ["phone", "手机号后四位"],
  ["pkg", "软件包名"],
  ["platform", "平台"],
  ["playlist", "播放列表"],
  ["pname", "产品名称"],
  ["pollution", "污染指标"],
  ["preview", "图片预览"],
  ["product", "内容分类"],
  ["products", "产品名称"],
  ["producttype", "产品类型"],
  ["ptype", "类型"],
  ["pub", "出版方 ID"],
  ["publication", "出版物"],
  ["punumber", "公开号"],
  ["qs", "查询参数"],
  ["quality", "质量"],
  ["qw", "关键词"],
  ["recommend", "仅精华主题"],
  ["reporter", "作者 UUID"],
  ["reposlug", "仓库名"],
  ["reqcode", "包裹编号"],
  ["routeparams", "附加路由参数"],
  ["sc", "分类"],
  ["scope", "栏目分类"],
  ["script", "脚本 ID"],
  ["searchcatcode", "分类名称"],
  ["searchparams", "搜索参数"],
  ["searchquerytype", "搜索类型"],
  ["seasonnumber", "季数"],
  ["securitykey", "安全密钥"],
  ["selname", "产品序列号"],
  ["series", "系列标识"],
  ["seriesname", "系列名称"],
  ["server", "服务器"],
  ["service", "服务类型"],
  ["sheet", "表单"],
  ["shownote", "显示说明"],
  ["showoriginalname", "显示原始名称"],
  ["showstyle", "展示样式"],
  ["since", "时间范围"],
  ["size", "返回数量"],
  ["sn", "动画编号"],
  ["sortreverse", "倒序方式"],
  ["sorttype", "排序方式"],
  ["space", "空间 ID"],
  ["spokenlanguage", "口语语言"],
  ["sport", "体育项目"],
  ["squads", "队伍"],
  ["staffpicks", "仅编辑精选"],
  ["state", "状态"],
  ["status", "状态"],
  ["store", "商店"],
  ["story", "故事类型"],
  ["studio", "工作室"],
  ["sub", "子分类"],
  ["subcate", "子分类"],
  ["subcategory", "子分类"],
  ["subcolumn", "子栏目"],
  ["subject", "学科"],
  ["subjecttype", "内容类型"],
  ["subpath", "子路径"],
  ["subreddit", "子版块"],
  ["subsite", "子站点"],
  ["subtype", "子分类"],
  ["suburl", "下级目录"],
  ["suffix", "路径后缀"],
  ["symbol", "股票代码"],
  ["tab", "栏目"],
  ["target", "计价货币"],
  ["team", "团队"],
  ["thread", "主题标识"],
  ["ticker", "股票代码"],
  ["timerange", "时间范围"],
  ["token", "访问令牌"],
  ["trackingnumber", "物流单号"],
  ["type1", "一级分类代码"],
  ["type2", "二级分类代码"],
  ["types", "类型"],
  ["usertype", "作者 ID"],
  ["val", "产品标识"],
  ["variant", "语言变体"],
  ["wd", "关键词"],
  ["word", "关键词"],
  ["workspace", "工作区"],
  ["xpt", "搜狐号 ID"],
]);

const PARAMETER_EXAMPLES = new Map([
  ["uid", "12345678"],
  ["userid", "12345678"],
  ["username", "alice"],
  ["user", "alice"],
  ["account", "alice"],
  ["handle", "alice"],
  ["channelid", "UCxxxxxxxx"],
  ["feedid", "123456"],
  ["owner", "openai"],
  ["repo", "openai-python"],
  ["branch", "main"],
  ["category", "technology"],
  ["tag", "ai"],
  ["topic", "artificial-intelligence"],
  ["keyword", "人工智能"],
  ["q", "人工智能"],
  ["url", "https://example.com/page"],
  ["site", "example.com"],
  ["domain", "example.com"],
  ["id", "123456"],
  ["date", "2026-07-16"],
  ["year", "2026"],
  ["country", "cn"],
  ["region", "beijing"],
  ["province", "guangdong"],
  ["city", "shanghai"],
  ["language", "zh-CN"],
  ["lang", "zh"],
  ["locale", "zh-CN"],
  ["sort", "hot"],
  ["order", "desc"],
  ["limit", "20"],
  ["page", "1"],
  ["pages", "1"],
  ["count", "20"],
]);

function parameterKey(value) {
  return text(value).replace(/[-_]/gu, "").toLowerCase();
}

function bridgeNameFor(record) {
  if (text(record.directoryType) !== "Bridge模板") {
    return "";
  }
  const compiledRoute = text(record.templateCompilation?.route);
  if (compiledRoute && !/^https?:\/\//iu.test(compiledRoute)) {
    return compiledRoute;
  }
  return list(record.sourceCandidates)
    .find((candidate) => candidate && !/^https?:\/\//iu.test(candidate)) || "";
}

function bridgeContextsFor(record) {
  const bridgeName = bridgeNameFor(record);
  const bridge = rssBridgeParameterCatalog.bridges?.[bridgeName];
  if (!bridge) {
    return [];
  }
  const contextName = bridgeContextFor(record) || "default";
  const contexts = [];
  if (bridge.contexts?.global) {
    contexts.push(bridge.contexts.global);
  }
  if (contextName !== "global" && bridge.contexts?.[contextName]) {
    contexts.push(bridge.contexts[contextName]);
  } else if (contextName === "global" && bridge.contexts?.global) {
    return [bridge.contexts.global];
  } else if (bridge.contexts?.default) {
    contexts.push(bridge.contexts.default);
  }
  return contexts;
}

function bridgeParameterMetadata(record, parameter) {
  for (const context of bridgeContextsFor(record).toReversed()) {
    const metadata = context?.parameters?.[parameter];
    if (metadata && typeof metadata === "object") {
      return metadata;
    }
  }
  return null;
}

function parameterTitleFromSource(parameter, metadata) {
  const source = [
    text(metadata?.name),
    text(metadata?.title),
    text(metadata?.description),
  ].join(" ").toLowerCase();
  const rules = [
    [/\b(user|username|author|account|creator)\b/u, "用户名"],
    [/\b(channel|column|section)\b/u, "频道或栏目"],
    [/\b(category|section|department)\b/u, "分类或栏目"],
    [/\b(tag|flair)\b/u, "标签"],
    [/\b(keyword|query|search|words?)\b/u, "搜索词"],
    [/\b(feed)\b/u, "订阅源"],
    [/\b(repository|repo)\b/u, "仓库"],
    [/\b(issue)\b/u, "议题编号"],
    [/\b(merge request)\b/u, "合并请求编号"],
    [/\b(epic)\b/u, "Epic 编号"],
    [/\b(package)\b/u, "软件包标识"],
    [/\b(host|domain)\b/u, "域名"],
    [/\b(url|uri|link|address)\b/u, "页面地址"],
    [/\b(sort|order)\b/u, "排序方式"],
    [/\b(time|period|range)\b/u, "时间范围"],
    [/\b(limit|count|number|amount|maximum|max)\b/u, "返回数量"],
    [/\b(price)\b/u, "价格"],
    [/\b(area|surface)\b/u, "面积"],
    [/\b(resolution)\b/u, "分辨率"],
    [/\b(content|article)\b/u, "内容处理方式"],
    [/\b(image|picture|banner)\b/u, "图片选项"],
    [/\b(video|trailer)\b/u, "视频选项"],
    [/\b(language|locale)\b/u, "语言"],
    [/\b(country|region|city|location|postal)\b/u, "地区"],
    [/\b(type|mode|style|format|filter)\b/u, "类型或筛选方式"],
  ];
  return rules.find(([pattern]) => pattern.test(source))?.[1]
    || PARAMETER_FALLBACK_TITLES.get(parameterKey(parameter))
    || (text(metadata?.type) === "checkbox"
      ? "功能开关"
      : text(metadata?.type) === "list"
        ? "选择项"
        : text(metadata?.type) === "number"
          ? "数值"
          : parameterKey(parameter).endsWith("id")
            ? "目标 ID"
            : "订阅参数");
}

function parameterHint(record, parameter) {
  const key = parameterKey(parameter);
  const routeHint = ROUTE_PARAMETER_HINTS.get(
    `${text(record.platformKey).toLowerCase()}:`
      + `${canonicalRsshubRoute(record.templateCompilation?.route).toLowerCase()}:`
      + `${text(parameter).toLowerCase()}`,
  );
  const bridgeMetadata = bridgeParameterMetadata(record, parameter);
  const bridgeHint = BRIDGE_PARAMETER_HINTS.get(
    `${bridgeNameFor(record)}:${bridgeContextFor(record) || "default"}:${parameter}`
      .toLowerCase(),
  );
  const hint = PARAMETER_HINTS.get(key)
    || PARAMETER_HINTS.get(text(parameter))
    || [...PARAMETER_HINTS.entries()].find(([candidate]) => parameterKey(candidate) === key)?.[1];
  const resolvedHint = routeHint || bridgeHint || hint;
  const title = resolvedHint?.[0]
    || parameterTitleFromSource(parameter, bridgeMetadata);
  const sourceDescription = [
    text(bridgeMetadata?.name),
    text(bridgeMetadata?.title),
    text(bridgeMetadata?.description),
  ].filter(Boolean).join("；");
  const example = text(routeHint?.[2])
    || text(bridgeMetadata?.exampleValue)
    || text(bridgeMetadata?.defaultValue)
    || PARAMETER_EXAMPLES.get(key)
    || "";
  const options = Array.isArray(bridgeMetadata?.options)
    ? bridgeMetadata.options
    : [];
  const platformName = text(record.platformName) || "目标平台";
  const baseDescription = resolvedHint?.[1]
    || (text(bridgeMetadata?.type) === "list"
      ? `请选择${platformName}该渠道支持的${title}。`
      : text(bridgeMetadata?.type) === "checkbox"
        ? `选择是否启用${platformName}该渠道的${title}。`
        : `填写${platformName}该渠道所需的${title}，可从目标页面地址、账号主页或渠道说明中找到。`);
  return {
    title,
    description: baseDescription,
    example,
    defaultValue: bridgeMetadata?.defaultValue ?? "",
    options,
    sourceDescription,
    type: text(bridgeMetadata?.type) || "text",
  };
}

function templateParameterKeys(record) {
  const parameters = list(record.parameters);
  if (text(record.directoryType) === "Bridge模板") {
    return [...new Set([
      ...bridgeContextsFor(record)
        .flatMap((context) => Object.keys(context?.parameters || {})),
      ...parameters,
    ])].sort();
  }
  const route = text(record.templateCompilation?.route);
  const placeholders = new Set();
  for (const match of route.matchAll(/:([A-Za-z][A-Za-z0-9_]*)(\?)?/gu)) {
    placeholders.add(parameterKey(match[1]));
  }
  for (const match of route.matchAll(/\{(?:urlEncode:)?([A-Za-z][A-Za-z0-9_]*)\}/gu)) {
    placeholders.add(parameterKey(match[1]));
  }
  return parameters.filter((parameter) => placeholders.has(parameterKey(parameter)));
}

function templateRequiredParameters(record, parameters) {
  const route = text(record.templateCompilation?.route);
  if (text(record.directoryType) === "Bridge模板") {
    return parameters.filter(
      (parameter) => bridgeParameterMetadata(record, parameter)?.required === true,
    );
  }
  return parameters.filter((parameter) => {
    const escaped = parameter.replace(/[.*+?^${}()|[\]\\]/gu, "\\$&");
    return new RegExp(`:${escaped}(?!\\?)`, "iu").test(route)
      || new RegExp(`\\{(?:urlEncode:)?${escaped}\\}`, "iu").test(route);
  });
}

function bridgeContextFor(record) {
  const channelKey = text(record.channelKey);
  const match = channelKey.match(/^bridge:[^:]+:(.+)$/iu);
  return match ? text(match[1]) : "";
}

function templateProviderTypeFor(record, route) {
  if (/^https?:\/\//iu.test(text(route))) {
    return "direct";
  }
  if (text(route).startsWith("/")) {
    return "rsshub";
  }
  if (text(record.directoryType) === "Bridge模板"
      || list(record.referenceProjects).some((project) => project.toLowerCase() === "rss-bridge")) {
    return "rss-bridge";
  }
  return "rsshub";
}

function canonicalRsshubRoute(value) {
  let route = text(value)
    .replaceAll("`", "")
    .replace(/buaaString\.raw/giu, "buaa");
  if (/^https?:\/\//iu.test(route)) {
    return route;
  }
  if (!route.startsWith("/")) {
    return route;
  }
  route = route.replace(/\/{2,}/gu, "/");
  const aliased = RSSHUB_ROUTE_ALIASES.get(route.toLowerCase());
  if (aliased) {
    route = aliased;
  }
  let wildcardIndex = 0;
  let patternDepth = 0;
  let normalized = "";
  for (const character of route) {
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
  route = normalized.replace(/\/{2,}/gu, "/");
  return route.length > 1 ? route.replace(/\/+$/u, "") : route;
}

function normalizedCatalogEvidenceValue(value) {
  const source = text(value)
    .replaceAll("`", "")
    .replace(/buaaString\.raw/giu, "buaa");
  if (/^https?:\/\//iu.test(source)) {
    return source;
  }
  const bilibiliPrefix = "RSS:bilibili:/bilibili/user/dynamic/:uid";
  if (source.toLowerCase() === bilibiliPrefix.toLowerCase()) {
    return `${bilibiliPrefix}/:routeparams?`;
  }
  const routeIndex = source.indexOf("/");
  if (routeIndex < 0) {
    return source;
  }
  const prefix = source.slice(0, routeIndex);
  const route = canonicalRsshubRoute(source.slice(routeIndex));
  return `${prefix}${route}`;
}

function providerBackedRecord(record) {
  const route = canonicalRsshubRoute(record.templateCompilation?.route)
    || list(record.sourceCandidates)
      .map(canonicalRsshubRoute)
      .find((candidate) => candidate.startsWith("/"))
    || "";
  if (!route) {
    return false;
  }
  return route.startsWith("/")
    || text(record.directoryType) === "Bridge模板"
    || list(record.referenceProjects).some((project) => (
      ["rsshub", "rss-bridge", "folo"].includes(project.toLowerCase())
    ));
}

function renderZeroInputRssHubRoute(routeTemplate, requiredParameters = []) {
  let route = canonicalRsshubRoute(routeTemplate);
  if (!route.startsWith("/") || route.includes("*") || list(requiredParameters).length > 0) {
    return "";
  }
  route = route.replace(/:\$\{(?:parameter\.)?[A-Za-z][A-Za-z0-9_.-]*\}\?/giu, "");
  if (/:\$\{(?:parameter\.)?[A-Za-z][A-Za-z0-9_.-]*\}/iu.test(route)) {
    return "";
  }
  route = route.replace(/:[A-Za-z][A-Za-z0-9_-]*(?:\{[^}]*\})?\?/gu, "");
  if (/:[A-Za-z][A-Za-z0-9_-]*(?:\{[^}]*\})?/u.test(route)
      || /\{[^}]+\}/u.test(route)
      || /\$\{[^}]+\}/u.test(route)) {
    return "";
  }
  route = route.replace(/\/{2,}/gu, "/");
  if (route.length > 1 && route.endsWith("/")) {
    route = route.slice(0, -1);
  }
  return route;
}

function zeroInputProviderDescriptor(record) {
  if (!record || text(record.directoryType) === "Feed目录") {
    return null;
  }
  if (text(record.channelKind) === "hotlist" && text(record.rankingRss) !== "是") {
    return null;
  }
  const compilation = record.templateCompilation || {};
  const compiledRoute = canonicalRsshubRoute(compilation.route);
  const sourceRoute = list(record.sourceCandidates)
    .map(canonicalRsshubRoute)
    .find((candidate) => candidate.startsWith("/"))
    || "";
  const bridgeRoute = text(record.directoryType) === "Bridge模板"
    ? list(record.sourceCandidates).find((candidate) => !/^https?:\/\//iu.test(candidate)) || ""
    : "";
  const routeTemplate = compiledRoute || sourceRoute || bridgeRoute;
  if (!routeTemplate || !providerBackedRecord(record)) {
    return null;
  }
  const providerType = routeTemplate.startsWith("/")
    ? "rsshub"
    : templateProviderTypeFor(record, routeTemplate);
  if (providerType === "rss-bridge") {
    const parameters = list(record.parameters);
    if (parameters.length > 0) {
      return null;
    }
    return {
      providerType,
      bridgeName: routeTemplate,
      bridgeContext: bridgeContextFor(record),
      defaultParameterKeys: [],
    };
  }
  if (providerType !== "rsshub") {
    return null;
  }
  const requiredParameters = list(compilation.requiredParameters);
  const renderedRoute = renderZeroInputRssHubRoute(routeTemplate, requiredParameters);
  if (!renderedRoute) {
    return null;
  }
  return {
    providerType,
    routeTemplate,
    route: renderedRoute,
    defaultParameterKeys: templateParameterKeys(record),
  };
}

function providerConfigFor(groupRecords, primaryRecord) {
  const verifiedDirectFeed = groupRecords.some((record) => (
    text(record.channelKind) === "rss"
      && !isTemplate(record)
      && Boolean(validHttpUrl(record.sourceUrl))
      && ["PASS", "PASS_WITH_FALLBACK"].includes(text(record.status))
  ));
  if (verifiedDirectFeed) {
    return null;
  }
  const ordered = [
    primaryRecord,
    ...groupRecords.filter((record) => record !== primaryRecord),
  ];
  for (const record of ordered) {
    const descriptor = zeroInputProviderDescriptor(record);
    if (descriptor) {
      return descriptor;
    }
  }
  return null;
}

function entryTypeFor(record, providerConfig) {
  if (text(record.channelKind) === "hotlist") {
    return "executable_channel";
  }
  if (providerConfig && text(record.status) !== "REFERENCE_OBSOLETE") {
    return "executable_channel";
  }
  return {
    参数模板: "route_template",
    Bridge模板: "bridge_template",
    Feed目录: "account_template",
  }[text(record.directoryType)] || "executable_channel";
}

function complianceStatusFor(record, entryType, providerConfig) {
  const status = text(record.status);
  if (status === "PASS" || status === "PASS_WITH_FALLBACK") {
    return "allowed";
  }
  if ((providerConfig || (entryType !== "executable_channel" && providerBackedRecord(record)))
      && ["NETWORK_RESTRICTED", "ANTI_BOT_RESTRICTED", "REQUIRES_CONFIGURATION"].includes(status)) {
    return "allowed";
  }
  if (status === "NETWORK_RESTRICTED"
      || status === "ANTI_BOT_RESTRICTED"
      || status === "REQUIRES_AUTH") {
    return "restricted";
  }
  if (status === "REFERENCE_OBSOLETE") {
    return "blocked";
  }
  if (isTemplate(record) && status === "REQUIRES_CONFIGURATION") {
    return "allowed";
  }
  return "review";
}

function configStatusFor(record, entryType, sourceKind, sourceUrl, providerConfig) {
  if (text(record.status) === "REFERENCE_OBSOLETE") {
    return "invalid";
  }
  if (entryType !== "executable_channel") {
    return record.templateCompilation?.compiled ? "ready" : "incomplete";
  }
  if (sourceKind === "rss" && sourceUrl) {
    return text(record.status) === "REQUIRES_AUTH" ? "incomplete" : "ready";
  }
  if (sourceKind === "rss" && providerConfig) {
    return text(record.status) === "REQUIRES_AUTH" ? "incomplete" : "ready";
  }
  return "incomplete";
}

function lifecycleStatusFor(
  record,
  entryType,
  sourceKind,
  configStatus,
  complianceStatus,
  providerConfig,
) {
  const status = text(record.status);
  if (status === "REFERENCE_OBSOLETE") {
    return "disabled";
  }
  if (entryType !== "executable_channel") {
    return complianceStatus === "allowed" && configStatus === "ready" ? "paused" : "disabled";
  }
  if (sourceKind === "rss"
      && (status === "PASS" || status === "PASS_WITH_FALLBACK")
      && configStatus === "ready"
      && complianceStatus === "allowed") {
    return "active";
  }
  if (sourceKind === "rss"
      && providerConfig
      && ["NETWORK_RESTRICTED", "ANTI_BOT_RESTRICTED", "REQUIRES_CONFIGURATION"].includes(status)
      && configStatus === "ready"
      && complianceStatus === "allowed") {
    return "active";
  }
  if (complianceStatus === "restricted") {
    return "restricted";
  }
  return "candidate";
}

function manualReasonFor(record, entryType, lifecycleStatus) {
  if (entryType === "executable_channel" && lifecycleStatus === "active") {
    return "none";
  }
  if (entryType !== "executable_channel" && lifecycleStatus === "paused") {
    return "none";
  }
  return {
    PASS: "none",
    PASS_WITH_FALLBACK: "none",
    REQUIRES_CONFIGURATION: "configuration_required",
    NETWORK_RESTRICTED: "network_restricted",
    ANTI_BOT_RESTRICTED: "anti_bot_restricted",
    REFERENCE_OBSOLETE: "reference_obsolete",
    REQUIRES_AUTH: "authentication_required",
    UPSTREAM_EMPTY: "upstream_empty",
    UPSTREAM_UNAVAILABLE: "upstream_unavailable",
  }[text(record.status)] || "validation_required";
}

function collectModeFor(record) {
  const expected = text(record.expectedMode).toLowerCase();
  return ["rss", "json", "html", "adapter"].includes(expected) ? expected : "adapter";
}

function adapterCodeFor(record, collectMode) {
  if (collectMode === "rss") {
    return "generic_rss";
  }
  if (collectMode === "json") {
    return "generic_json";
  }
  if (collectMode === "html") {
    return "generic_html";
  }
  if (text(record.actualMode) === "rss" || text(record.rankingRss) === "是") {
    return "rss_hotlist_adapter";
  }
  return "reference_pending";
}

const XUEQIU_MARKET_TYPES = new Map([
  ["market-sha", ["sha", "ZH"]],
  ["market-shb", ["shb", "ZH"]],
  ["market-sza", ["sza", "ZH"]],
  ["market-szb", ["szb", "ZH"]],
  ["market-cyb", ["cyb", "ZH"]],
  ["market-hk", ["hk", "HK"]],
  ["market-us", ["us", "US"]],
]);

const RESTRICTED_CHANNEL_OVERRIDES = new Map([
  [
    "fishpi:fishpi",
    {
      configStatus: "incomplete",
      complianceStatus: "restricted",
      lifecycleStatus: "restricted",
      authMode: "manual_cookie",
      manualRequiredReason: "authentication_required",
      reasonCode: "authentication_required",
      suggestedAction: "需要用户提供有效登录 Cookie；当前不进入自动采集。",
    },
  ],
  [
    "dongchedi:hot-search",
    {
      configStatus: "incomplete",
      complianceStatus: "restricted",
      lifecycleStatus: "restricted",
      authMode: "manual_worker",
      manualRequiredReason: "authentication_required",
      reasonCode: "login_required",
      suggestedAction: "当前页面要求登录，需后续接入受限 Worker 或公开接口后再恢复采集。",
    },
  ],
]);

function restrictedChannelOverrideFor(record) {
  return RESTRICTED_CHANNEL_OVERRIDES.get(
    `${text(record.platformKey)}:${text(record.channelKey)}`,
  ) || null;
}

function hiddenTemplateReasonFor(record) {
  if (text(record.platformKey) === "gitlabissue"
      && text(record.channelKey) === "bridge:GitlabIssueBridge:global") {
    return "rss_bridge_shared_global_context";
  }
  return "";
}

function jsonHotlistRuntime(sourceName, apiUrl, homeUrl, configJson) {
  return {
    sourceKind: "json",
    collectMode: "json",
    adapterCode: "generic_json",
    sourceUrl: apiUrl,
    homeUrl,
    validationStatus: "PASS",
    validationReasonCode: "runtime_configuration_verified",
    validationEnvironment: "builtin-runtime-config-v1",
    suggestedAction: "已接入通用 JSON 采集运行时。",
    configJson: {
      schemaVersion: "inspiration-channel-v1",
      sourceName,
      apiUrl,
      ...configJson,
    },
  };
}

function htmlHotlistRuntime(sourceName, pageUrl, homeUrl, configJson) {
  return {
    sourceKind: "html",
    collectMode: "html",
    adapterCode: "generic_html",
    sourceUrl: pageUrl,
    homeUrl,
    validationStatus: "PASS",
    validationReasonCode: "runtime_configuration_verified",
    validationEnvironment: "builtin-runtime-config-v1",
    suggestedAction: "已接入通用 HTML 采集运行时。",
    configJson: {
      schemaVersion: "inspiration-channel-v1",
      sourceName,
      pageUrl,
      ...configJson,
    },
  };
}

function builtinHotlistRuntimeFor(record) {
  if (text(record.platformKey) === "baidu" && text(record.channelKey) === "tv-ranking") {
    return htmlHotlistRuntime(
      text(record.channelName) || "百度电视剧榜",
      "https://top.baidu.com/board?tab=teleplay",
      "https://top.baidu.com/",
      {
        referer: "https://top.baidu.com/",
        itemSelector: "main [class*='category-wrap_']",
        externalIdSelector: "a[class*='title_']",
        externalIdAttribute: "href",
        titleSelector: "a[class*='title_']",
        urlSelector: "a[class*='title_']",
        urlAttribute: "href",
        summarySelector: "[class*='desc_']",
        imageSelector: "a[class*='img-wrapper_'] img",
        imageAttribute: "src",
        hotSelector: "[class*='hot-index_']",
        rankSelector: "[class*='index_']",
        metricSelectors: {
          hot: "[class*='hot-index_']",
        },
        headers: {
          "User-Agent": "Mozilla/5.0",
          "Accept-Language": "zh-CN,zh;q=0.9",
        },
      },
    );
  }
  if (text(record.platformKey) === "autohome"
      && text(record.channelKey) === "article-ranking") {
    return jsonHotlistRuntime(
      text(record.channelName) || "汽车之家文章榜",
      "https://content.api.autohome.com.cn/pc/rank/list?size=50&ranktype=3",
      "https://www.autohome.com.cn/",
      {
        itemsPath: "result",
        externalIdPath: "bizId",
        titlePath: "title",
        urlPath: "url",
        summaryPath: "subtitle",
        hotPath: "order",
        rawHeatTextPath: "subtitle",
        metricPaths: {
          order: "order",
        },
      },
    );
  }
  if (text(record.platformKey) === "autohome"
      && text(record.channelKey) === "video-ranking") {
    return jsonHotlistRuntime(
      text(record.channelName) || "汽车之家视频榜",
      "https://content.api.autohome.com.cn/pc/rank/list?size=50&ranktype=2",
      "https://www.autohome.com.cn/",
      {
        itemsPath: "result",
        externalIdPath: "bizId",
        titlePath: "title",
        urlPath: "url",
        summaryPath: "subtitle",
        hotPath: "order",
        rawHeatTextPath: "subtitle",
        metricPaths: {
          order: "order",
        },
      },
    );
  }
  if (text(record.platformKey) === "kugou"
      && text(record.channelKey) === "music-ranking") {
    return htmlHotlistRuntime(
      text(record.channelName) || "酷狗音乐榜",
      "https://www.kugou.com/yy/rank/home",
      "https://www.kugou.com/",
      {
        referer: "https://www.kugou.com/",
        itemSelector: ".pc_temp_songlist > ul > li[data-eid]",
        externalIdAttribute: "data-eid",
        titleSelector: "a.pc_temp_songname",
        urlSelector: "a.pc_temp_songname",
        urlAttribute: "href",
        summarySelector: ".pc_temp_time",
        rankSelector: ".pc_temp_num",
        metricSelectors: {
          duration: ".pc_temp_time",
        },
        headers: {
          "User-Agent": "Mozilla/5.0",
          "Accept-Language": "zh-CN,zh;q=0.9",
        },
      },
    );
  }
  if (text(record.platformKey) !== "xueqiu") {
    return null;
  }
  const market = XUEQIU_MARKET_TYPES.get(text(record.channelKey));
  if (!market) {
    return null;
  }
  const [type, marketCode] = market;
  const apiUrl = "https://stock.xueqiu.com/v5/stock/screener/quote/list.json"
    + `?page=1&size=50&order_by=percent&type=${type}&market=${marketCode}&order=desc`;
  return {
    sourceKind: "custom",
    collectMode: "adapter",
    adapterCode: "xueqiu_hotstock",
    sourceUrl: apiUrl,
    homeUrl: "https://xueqiu.com/hq",
    validationStatus: "PASS",
    validationReasonCode: "runtime_configuration_verified",
    validationEnvironment: "builtin-runtime-config-v1",
    suggestedAction: "已接入雪球 Cookie 预请求和内置 JSON Adapter。",
    configJson: {
      schemaVersion: "inspiration-channel-v1",
      sourceName: text(record.channelName) || `雪球 ${type.toUpperCase()} 涨幅榜`,
      apiUrl,
      referer: "https://xueqiu.com/hq",
      preflight: {
        url: "https://xueqiu.com/hq",
        captureCookies: true,
      },
      itemsPath: "data.list",
      externalIdPath: "symbol",
      titlePath: "name",
      urlTemplate: "https://xueqiu.com/S/{symbol}",
      summaryPath: "name",
      hotPath: "percent",
      rawHeatTextPath: "percent",
      metricPaths: {
        current: "current",
        change: "chg",
        percent: "percent",
        marketCapital: "market_capital",
      },
      headers: {
        Referer: "https://xueqiu.com/hq",
        "Accept-Language": "zh-CN,zh;q=0.9",
      },
    },
  };
}

function templateSchemaFor(record) {
  if (!isTemplate(record)) {
    return {};
  }
  const parameters = templateParameterKeys(record);
  const required = templateRequiredParameters(record, parameters);
  return {
    type: "object",
    required,
    properties: Object.fromEntries(parameters.map((parameter) => {
      const hint = parameterHint(record, parameter);
      const isRequired = required.includes(parameter);
      return [
        parameter,
        {
          type: "string",
          minLength: isRequired ? 1 : 0,
          title: hint.title,
          description: `${hint.description}${isRequired ? "" : "该参数可选，不确定时可留空。"}`,
          placeholder: hint.example ? `例如：${hint.example}` : `请输入${hint.title}`,
          example: hint.example,
          ...(hint.sourceDescription ? { sourceDescription: hint.sourceDescription } : {}),
          ...(hint.defaultValue !== "" ? { default: hint.defaultValue } : {}),
          ...(hint.options.length > 0 ? { options: hint.options } : {}),
        },
      ];
    })),
  };
}

function runtimeEvidenceSummary(record) {
  const evidence = record.runtimeEvidence;
  if (!evidence || typeof evidence !== "object") {
    return null;
  }
  const fieldCoverage = text(evidence.fieldCoverageJson);
  let fieldCoverageJson = {};
  if (fieldCoverage) {
    try {
      fieldCoverageJson = JSON.parse(fieldCoverage);
    } catch {
      fieldCoverageJson = {};
    }
  }
  return {
    schemaVersion: text(evidence.schemaVersion),
    channelId: Number(evidence.channelId || 0),
    collectConfigHash: text(evidence.collectConfigHash),
    adapterCode: text(evidence.adapterCode),
    adapterVersion: text(evidence.adapterVersion),
    configVersion: text(evidence.configVersion),
    statusCode: Number(evidence.statusCode || 0),
    itemCount: Number(evidence.itemCount || 0),
    latencyMillis: Number(evidence.latencyMillis || 0),
    errorCode: text(evidence.errorCode),
    message: text(evidence.message),
    registrableDomain: text(evidence.registrableDomain),
    startedAt: text(evidence.startedAt),
    completedAt: text(evidence.completedAt),
    fieldCoverageJson,
  };
}

function channelConfigFor(
  record,
  entryType,
  sourceKind,
  hotlistEnabled,
  sourceUrl,
  providerConfig,
) {
  const config = {
    schemaVersion: "inspiration-channel-v1",
    inventoryKey: normalizedCatalogEvidenceValue(record.inventoryKey),
    sourceName: text(record.channelName) || text(record.platformName),
    directoryType: text(record.directoryType),
    sourceCandidates: list(record.sourceCandidates).map((candidate) => (
      candidate.startsWith("/")
        ? canonicalRsshubRoute(candidate)
        : normalizedCatalogEvidenceValue(candidate)
    )),
    referenceProjects: list(record.referenceProjects),
  };
  if (sourceKind === "rss" && entryType === "executable_channel") {
    if (providerConfig) {
      config.providerManaged = true;
      config.providerType = providerConfig.providerType;
      if (providerConfig.providerType === "rss-bridge") {
        config.bridgeName = providerConfig.bridgeName;
        config.bridgeContext = providerConfig.bridgeContext || "default";
      } else {
        config.routeTemplate = canonicalRsshubRoute(providerConfig.routeTemplate);
        config.route = canonicalRsshubRoute(providerConfig.route)
          || config.routeTemplate;
        config.defaultParameterKeys = providerConfig.defaultParameterKeys || [];
      }
    } else {
      config.feedUrl = sourceUrl;
    }
    config.feedKind = hotlistEnabled ? "hotlist" : "subscription";
    if (hotlistEnabled) {
      config.rankingOrder = "feed_order";
      config.snapshotMode = "full";
      config.minimumSnapshotItemCount = 1;
    }
  } else if (entryType !== "executable_channel") {
    const compiledRoute = canonicalRsshubRoute(record.templateCompilation?.route);
    const rsshubRoute = list(record.sourceCandidates)
      .map(canonicalRsshubRoute)
      .find((candidate) => candidate.startsWith("/"))
      || "";
    const route = (
      compiledRoute.startsWith("/")
        || /^https?:\/\//iu.test(compiledRoute)
        || text(record.directoryType) === "Bridge模板"
    )
      ? compiledRoute
      : rsshubRoute
      || compiledRoute
      || list(record.sourceCandidates)[0]
      || sourceUrl;
    const providerType = templateProviderTypeFor(record, route);
    const persistedRoute = providerType === "rsshub"
      ? canonicalRsshubRoute(route)
      : route;
    config.requiresInstantiation = true;
    config.parameters = templateParameterKeys(record);
    config.route = persistedRoute;
    config.providerType = providerType;
    if (providerType === "direct") {
      config.feedUrlTemplate = persistedRoute;
    } else if (providerType === "rss-bridge") {
      config.bridgeName = persistedRoute;
      config.bridgeContext = bridgeContextFor(record);
    } else {
      config.routeTemplate = persistedRoute;
    }
    config.templateCompilation = {
      ...(record.templateCompilation || {}),
      route: canonicalRsshubRoute(record.templateCompilation?.route),
    };
  } else {
    config.catalogOnly = true;
    config.expectedMode = text(record.expectedMode);
    config.rankingRss = text(record.rankingRss);
  }
  return config;
}

function globalChannelKey(record) {
  const kind = text(record.channelKind) === "hotlist" ? "hot" : "rss";
  const platform = text(record.platformKey).toLowerCase()
    .replace(/[^a-z0-9]+/gu, "-")
    .replace(/^-+|-+$/gu, "")
    .slice(0, 36) || "platform";
  const channel = text(record.channelKey).toLowerCase()
    .replace(/[^a-z0-9]+/gu, "-")
    .replace(/^-+|-+$/gu, "")
    .slice(0, 54) || "channel";
  const suffix = sha256(record.inventoryKey).slice(0, 12);
  const prefix = `catalog-${kind}-${platform}-${channel}`;
  return `${prefix.slice(0, MAX_CHANNEL_KEY_LENGTH - suffix.length - 1)}-${suffix}`;
}

function normalizedRoute(value) {
  const route = canonicalRsshubRoute(value).toLowerCase();
  if (!route.startsWith("/")) {
    return "";
  }
  return route.replace(/\/+$/u, "") || "/";
}

function routeKeys(record) {
  return [...new Set([
    ...list(record.sourceCandidates),
    text(record.templateCompilation?.route),
  ].map(normalizedRoute).filter(Boolean))].sort();
}

function runtimeChannelId(record) {
  const channelId = Number(record.runtimeEvidence?.channelId || 0);
  return Number.isSafeInteger(channelId) && channelId > 0 ? channelId : 0;
}

function runtimeUsesRss(record) {
  return text(record.actualMode).toLowerCase() === "rss"
    || text(record.runtimeEvidence?.adapterCode) === "rss_hotlist_adapter";
}

function runtimeUsesNonRss(record) {
  return runtimeChannelId(record) > 0 && !runtimeUsesRss(record);
}

function buildChannelGroups(records) {
  const parent = new Map(records.map((record) => [record.inventoryKey, record.inventoryKey]));

  function find(key) {
    const current = parent.get(key);
    if (current === key) {
      return key;
    }
    const root = find(current);
    parent.set(key, root);
    return root;
  }

  function union(left, right) {
    const leftRoot = find(left);
    const rightRoot = find(right);
    if (leftRoot === rightRoot) {
      return;
    }
    const [first, second] = [leftRoot, rightRoot].sort();
    parent.set(second, first);
  }

  for (const equivalenceGroup of EXPLICIT_CHANNEL_EQUIVALENCE_GROUPS) {
    for (const inventoryKey of equivalenceGroup) {
      if (!parent.has(inventoryKey)) {
        throw new Error(`Explicit channel equivalence key not found: ${inventoryKey}`);
      }
    }
    for (const inventoryKey of equivalenceGroup.slice(1)) {
      union(equivalenceGroup[0], inventoryKey);
    }
  }

  const runtimeOwners = new Map();
  const executableRssByUrl = new Map();
  const rssRouteSignatureOwners = new Map();
  const rssByRoute = new Map();

  for (const record of records) {
    const channelId = runtimeChannelId(record);
    if (channelId) {
      const owner = runtimeOwners.get(channelId);
      if (owner) {
        union(owner, record.inventoryKey);
      } else {
        runtimeOwners.set(channelId, record.inventoryKey);
      }
    }

    if (text(record.channelKind) !== "rss") {
      continue;
    }
    const routes = routeKeys(record);
    for (const route of routes) {
      if (!rssByRoute.has(route)) {
        rssByRoute.set(route, new Map());
      }
      rssByRoute.get(route).set(record.inventoryKey, record);
    }
    if (isTemplate(record) && routes.length > 0) {
      const signature = `${text(record.platformKey)}:${routes.join("|")}`;
      const owner = rssRouteSignatureOwners.get(signature);
      if (owner) {
        union(owner, record.inventoryKey);
      } else {
        rssRouteSignatureOwners.set(signature, record.inventoryKey);
      }
    }
    if (!isTemplate(record)) {
      const sourceUrl = validHttpUrl(record.sourceUrl);
      if (sourceUrl) {
        const owner = executableRssByUrl.get(sourceUrl);
        if (owner) {
          union(owner, record.inventoryKey);
        } else {
          executableRssByUrl.set(sourceUrl, record.inventoryKey);
        }
      }
    }
  }

  for (const record of records) {
    if (text(record.channelKind) !== "hotlist") {
      continue;
    }
    const sourceUrl = validHttpUrl(record.sourceUrl);
    if (sourceUrl
        && executableRssByUrl.has(sourceUrl)
        && (runtimeUsesRss(record) || text(record.rankingRss) === "是")) {
      union(record.inventoryKey, executableRssByUrl.get(sourceUrl));
    }
    if (text(record.rankingRss) !== "是" || runtimeUsesNonRss(record)) {
      continue;
    }
    const matches = new Map();
    for (const route of routeKeys(record)) {
      for (const [inventoryKey, candidate] of rssByRoute.get(route) || []) {
        matches.set(inventoryKey, candidate);
      }
    }
    if (matches.size === 1) {
      union(record.inventoryKey, [...matches.keys()][0]);
    }
  }

  const groups = new Map();
  for (const record of records) {
    const root = find(record.inventoryKey);
    if (!groups.has(root)) {
      groups.set(root, []);
    }
    groups.get(root).push(record);
  }
  return [...groups.values()]
    .map((groupRecords) => groupRecords.slice().sort(
      (left, right) => left.inventoryKey.localeCompare(right.inventoryKey),
    ))
    .sort((left, right) => left[0].inventoryKey.localeCompare(right[0].inventoryKey));
}

function primaryRecordFor(groupRecords) {
  const executable = groupRecords.filter((record) => !isTemplate(record));
  const verifiedExecutable = executable.filter((record) => runtimeChannelId(record) > 0);
  const rssExecutable = executable.filter((record) => (
    text(record.channelKind) === "rss" && validHttpUrl(record.sourceUrl)
  ));
  const candidates = verifiedExecutable.length > 0
    ? verifiedExecutable
    : rssExecutable.length > 0
      ? rssExecutable
      : executable.length > 0
        ? executable
        : groupRecords;
  return candidates.slice().sort((left, right) => {
    const leftRuntime = runtimeChannelId(left) > 0 ? 0 : 1;
    const rightRuntime = runtimeChannelId(right) > 0 ? 0 : 1;
    const leftPass = ["PASS", "PASS_WITH_FALLBACK"].includes(text(left.status)) ? 0 : 1;
    const rightPass = ["PASS", "PASS_WITH_FALLBACK"].includes(text(right.status)) ? 0 : 1;
    return leftRuntime - rightRuntime
      || leftPass - rightPass
      || left.inventoryKey.localeCompare(right.inventoryKey);
  })[0];
}

function sourceKindFor(groupRecords, primaryRecord, collectMode, providerConfig) {
  if (providerConfig) {
    return "rss";
  }
  if (groupRecords.some((record) => text(record.channelKind) === "rss")
      || groupRecords.some(runtimeUsesRss)) {
    return "rss";
  }
  const actualMode = text(primaryRecord.actualMode).toLowerCase();
  if (["rss", "json", "html"].includes(actualMode)) {
    return actualMode;
  }
  return ["rss", "json", "html"].includes(collectMode) ? collectMode : "custom";
}

function sourceUrlFor(groupRecords, primaryRecord) {
  const primaryUrl = validHttpUrl(primaryRecord.sourceUrl);
  if (primaryUrl) {
    return primaryUrl;
  }
  return groupRecords
    .filter((record) => !isTemplate(record))
    .map((record) => ({
      record,
      sourceUrl: validHttpUrl(record.sourceUrl),
    }))
    .filter((item) => item.sourceUrl)
    .sort((left, right) => {
      const leftRss = text(left.record.channelKind) === "rss" ? 0 : 1;
      const rightRss = text(right.record.channelKind) === "rss" ? 0 : 1;
      const leftPass = ["PASS", "PASS_WITH_FALLBACK"].includes(text(left.record.status)) ? 0 : 1;
      const rightPass = ["PASS", "PASS_WITH_FALLBACK"].includes(text(right.record.status)) ? 0 : 1;
      return leftRss - rightRss
        || leftPass - rightPass
        || left.record.inventoryKey.localeCompare(right.record.inventoryKey);
    })
    .map((item) => item.sourceUrl)[0] || "";
}

function hotlistEnabledFor(groupRecords) {
  const containsHotlist = groupRecords.some(
    (item) => text(item.channelKind) === "hotlist",
  );
  if (!containsHotlist) {
    return false;
  }
  const belongsToXueqiu = groupRecords.some(
    (item) => text(item.platformKey).toLowerCase() === "xueqiu",
  );
  return !belongsToXueqiu || groupRecords.some(
    (item) => XUEQIU_HOTLIST_INVENTORY_KEYS.has(item.inventoryKey),
  );
}

function normalizedDisplayName(value) {
  return text(value)
    .normalize("NFKC")
    .toLocaleLowerCase()
    .replace(/[\s\-_/|·:：()[\]（）]+/gu, "");
}

function channelDescriptionFor({
  platformName,
  channelName,
  hotlistEnabled,
  subscriptionEnabled,
  entryType,
  categoryKeys,
  categoryDefinitions,
}) {
  const platform = text(platformName);
  const channel = text(channelName);
  const sameName = normalizedDisplayName(platform) === normalizedDisplayName(channel);
  const subject = sameName || !channel
    ? platform || channel || "该频道"
    : `${platform || "该平台"}的${channel}`;
  const categoryLabels = [...new Set(
    list(categoryKeys)
      .map((key) => text(categoryDefinitions.get(key)))
      .filter((label) => label && !["待核验", "其他", "未分类"].includes(label)),
  )].slice(0, 2);

  if (hotlistEnabled) {
    return subscriptionEnabled
      ? `${subject}，展示实时热门内容并支持订阅。`
      : `${subject}，展示实时热门内容。`;
  }
  if (entryType !== "executable_channel") {
    return `${subject}订阅模板，填写必要参数后即可订阅。`;
  }
  if (categoryLabels.length > 0) {
    return `${subject}，提供${categoryLabels.join("、")}类订阅内容。`;
  }
  return `${subject}，提供最新订阅内容。`;
}

function buildChannels(channelGroups, channelIds, sourceClassification) {
  const channelKeys = new Set();
  return channelGroups.map((groupRecords, index) => {
    const record = primaryRecordFor(groupRecords);
    const inventoryKeys = groupRecords.map((item) => item.inventoryKey);
    const renderedInventoryKeys = inventoryKeys.map(normalizedCatalogEvidenceValue);
    const groupKey = inventoryKeys.join("|");
    const builtinRuntime = builtinHotlistRuntimeFor(record);
    const providerConfig = providerConfigFor(groupRecords, record);
    const entryType = entryTypeFor(record, providerConfig);
    const hotlistEnabled = hotlistEnabledFor(groupRecords);
    const subscriptionEnabled = groupRecords.some((item) => text(item.channelKind) === "rss")
      || groupRecords.some(runtimeUsesRss);
    const primaryCollectMode = collectModeFor(record);
    const sourceKind = builtinRuntime?.sourceKind
      || sourceKindFor(groupRecords, record, primaryCollectMode, providerConfig);
    const collectMode = builtinRuntime?.collectMode
      || (entryType === "executable_channel"
        && sourceKind === "rss"
        && hotlistEnabled
        ? "adapter"
        : primaryCollectMode);
    const sourceUrl = builtinRuntime?.sourceUrl
      || (entryType === "executable_channel" && !providerConfig
        ? sourceUrlFor(groupRecords, record)
        : "");
    const configStatus = builtinRuntime
      ? "ready"
      : configStatusFor(
        record,
        entryType,
        sourceKind,
        sourceUrl,
        providerConfig,
      );
    const restrictedOverride = restrictedChannelOverrideFor(record);
    const complianceStatus = restrictedOverride?.complianceStatus || (builtinRuntime
      ? "allowed"
      : complianceStatusFor(record, entryType, providerConfig));
    const effectiveConfigStatus = restrictedOverride?.configStatus || configStatus;
    const hiddenTemplateReason = hiddenTemplateReasonFor(record);
    const lifecycleStatus = hiddenTemplateReason
      ? "restricted"
      : restrictedOverride?.lifecycleStatus || (builtinRuntime
      ? "active"
      : lifecycleStatusFor(
        record,
        entryType,
        sourceKind,
        effectiveConfigStatus,
        complianceStatus,
        providerConfig,
      ));
    const manualRequiredReason = restrictedOverride?.manualRequiredReason
      || (text(record.channelKind) === "hotlist"
        && entryType === "executable_channel"
        && effectiveConfigStatus !== "ready"
      ? "configuration_required"
      : manualReasonFor(record, entryType, lifecycleStatus));
    const manualRequired = manualRequiredReason !== "none";
    const subscriptionCatalogVisible = !hiddenTemplateReason
      && subscriptionEnabled && groupRecords.some((item) => (
      isTemplate(item)
        ? lifecycleStatus === "paused" && complianceStatus === "allowed"
        : text(item.channelKind) === "rss"
          && lifecycleStatus === "active"
          && complianceStatus === "allowed"
    ));
    const followable = entryType === "executable_channel"
      && lifecycleStatus === "active"
      && effectiveConfigStatus === "ready"
      && complianceStatus === "allowed"
      && (hotlistEnabled || subscriptionEnabled);
    const collectPolicy = !followable ? "manual" : hotlistEnabled ? "always" : "on_follow";
    const templateSchemaJson = templateSchemaFor(record);
    const configJson = builtinRuntime
      ? structuredClone(builtinRuntime.configJson)
      : channelConfigFor(
        record,
        entryType,
        sourceKind,
        hotlistEnabled,
        sourceUrl,
        providerConfig,
      );
    configJson.inventoryKey ||= record.inventoryKey;
    configJson.sourceCandidates ||= list(record.sourceCandidates);
    configJson.referenceProjects ||= list(record.referenceProjects);
    configJson.inventoryKeys = inventoryKeys;
    configJson.sourceKind = sourceKind;
    configJson.hotlistEnabled = hotlistEnabled;
    configJson.subscriptionEnabled = subscriptionEnabled;
    if (groupRecords.some((item) => text(item.platformKey).toLowerCase() === "xueqiu")) {
      configJson.hotlistPolicyVersion = XUEQIU_HOTLIST_POLICY_VERSION;
    }
    const effectiveValidationStatus = hiddenTemplateReason
      ? "DISABLED"
      : restrictedOverride?.complianceStatus === "restricted"
      ? "REQUIRES_AUTH"
      : builtinRuntime?.validationStatus || text(record.status);
    const effectiveValidationReasonCode = hiddenTemplateReason
      || restrictedOverride?.reasonCode
      || builtinRuntime?.validationReasonCode
      || text(record.reasonCode);
    const effectiveValidationEnvironment = builtinRuntime?.validationEnvironment
      || text(record.validationEnvironment);
    const effectiveSuggestedAction = restrictedOverride?.suggestedAction
      || builtinRuntime?.suggestedAction
      || text(record.suggestedAction);
    const channelKey = globalChannelKey(record);
    if (channelKeys.has(channelKey)) {
      throw new Error(`Duplicate generated channel key: ${channelKey}`);
    }
    channelKeys.add(channelKey);
    const generatedChannelId = String(channelIds.get(groupKey));
    const sourceEvidence = sourceClassification.channels.get(generatedChannelId)
      || inventoryKeys
        .map((inventoryKey) => sourceClassification.channelsByInventoryKey.get(inventoryKey))
        .find(Boolean);
    const categoryKeys = [...new Set(
      list(sourceEvidence?.classification?.categoryKeys || [sourceEvidence?.classification?.categoryKey])
        .filter((key) => key && key !== "pending_review"),
    )];
    const canonicalPlatformKey = text(sourceEvidence?.canonicalPlatformKey)
      || text(record.platformKey);
    const canonicalPlatformName = text(sourceEvidence?.canonicalPlatformName)
      || text(record.platformName)
      || canonicalPlatformKey;
    const channelName = text(record.channelName) || text(record.channelKey) || "未命名渠道";
    const channelDescription = channelDescriptionFor({
      platformName: canonicalPlatformName,
      channelName,
      hotlistEnabled,
      subscriptionEnabled,
      entryType,
      categoryKeys,
      categoryDefinitions: sourceClassification.definitions,
    });
    const validationMeta = {
      generatedCatalog: true,
      validationInventoryKey: normalizedCatalogEvidenceValue(record.inventoryKey),
      validationInventoryKeys: renderedInventoryKeys,
      workbookHash: record.workbookHash,
      workbookSheet: text(record.sheet),
      workbookRowNumber: Number(record.rowNumber || 0),
      originalChannelKey: normalizedCatalogEvidenceValue(record.channelKey),
      channelKind: text(record.channelKind),
      directoryType: text(record.directoryType),
      sourceStatus: text(record.sourceStatus),
      sourceValidationStatus: text(record.sourceValidationStatus),
      workbookLifecycle: text(record.lifecycle),
      validationStatus: effectiveValidationStatus,
      validationReasonCode: effectiveValidationReasonCode,
      validationEnvironment: effectiveValidationEnvironment,
      validatedAt: text(record.validatedAt),
      diagnosticLabels: builtinRuntime
        ? ["runtime_configuration_verified"]
        : restrictedOverride
          ? [effectiveValidationReasonCode]
          : list(record.diagnosticLabels),
      referenceProjects: [...new Set(
        groupRecords.flatMap((item) => list(item.referenceProjects)),
      )].sort(),
      suggestedAction: effectiveSuggestedAction,
      rankingRss: text(record.rankingRss),
      foldedInstanceCount: Number(record.foldedInstanceCount || 0),
      instanceExample: text(record.instanceExample),
      dataLevel: text(record.dataLevel),
      canonicalSourceUrl: sourceUrl,
      mergedInventoryCount: inventoryKeys.length,
      mergedInventoryEvidence: groupRecords.map((item) => ({
        inventoryKey: normalizedCatalogEvidenceValue(item.inventoryKey),
        channelKind: text(item.channelKind),
        directoryType: text(item.directoryType),
        status: effectiveValidationStatus,
        sourceStatus: text(item.status),
        runtimeChannelId: runtimeChannelId(item),
      })),
      runtimeEvidence: builtinRuntime
        ? {
            schemaVersion: "builtin-runtime-evidence-v1",
            adapterCode: builtinRuntime.adapterCode,
            validationEnvironment: builtinRuntime.validationEnvironment,
            sourceUrl,
          }
        : runtimeEvidenceSummary(record),
      providerManaged: Boolean(providerConfig),
      providerType: providerConfig?.providerType || "",
      runtimeImplementation: builtinRuntime?.adapterCode || "",
      sourceClassification: {
        categoryKeys,
        confidence: text(sourceEvidence?.classification?.confidence) || "low",
        canonicalPlatformKey,
        canonicalPlatformName,
      },
      ...(canonicalPlatformKey === "xueqiu"
        ? { hotlistPolicyVersion: XUEQIU_HOTLIST_POLICY_VERSION }
        : {}),
    };
    return {
      id: channelIds.get(groupKey),
      platformKey: canonicalPlatformKey,
      platformName: canonicalPlatformName,
      sourcePlatformKey: text(record.platformKey),
      sourcePlatformName: text(record.platformName),
      platformRegion: text(record.platformRegion),
      inventoryKey: normalizedCatalogEvidenceValue(record.inventoryKey),
      inventoryKeys: renderedInventoryKeys,
      runtimeChannelIds: [...new Set(
        groupRecords.map(runtimeChannelId).filter((channelId) => channelId > 0),
      )].sort((left, right) => left - right),
      channelKey,
      channelName,
      channelDescription,
      sourceKind,
      hotlistEnabled,
      subscriptionEnabled,
      entryType,
      templateVersion: entryType === "executable_channel" ? "none" : "v1",
      subscriptionCatalogVisible,
      followable,
      collectPolicy,
      collectMode,
      adapterCode: builtinRuntime?.adapterCode
        || (sourceKind === "rss" && hotlistEnabled && entryType === "executable_channel"
        ? "rss_hotlist_adapter"
        : adapterCodeFor(record, collectMode)),
      authMode: restrictedOverride?.authMode
        || (text(record.status) === "REQUIRES_AUTH" ? "custom" : "none"),
      sourceUrl,
      homeUrl: builtinRuntime?.homeUrl || homeUrlFor({ ...record, sourceUrl }),
      templateSchemaJson,
      configStatus: effectiveConfigStatus,
      configHash: sha256(JSON.stringify(configJson)),
      configJson,
      refreshIntervalSeconds: hotlistEnabled ? 600 : 3600,
      priority: hotlistEnabled ? 400 : 600,
      lifecycleStatus,
      complianceStatus,
      complianceJson: {
        inventoryKeys: renderedInventoryKeys,
        validationStatus: effectiveValidationStatus,
        reasonCode: effectiveValidationReasonCode,
        validationEnvironment: effectiveValidationEnvironment,
        validatedAt: text(record.validatedAt),
        suggestedAction: effectiveSuggestedAction,
      },
      manualRequired,
      manualRequiredReason,
      sortWeight: (hotlistEnabled ? 10_000 : 20_000) + index,
      meta: validationMeta,
      sourceClassification: sourceEvidence,
    };
  });
}

function platformTypeFromCategories(categoryKeys) {
  const categories = new Set(categoryKeys);
  if (categories.has("social")) {
    return "social";
  }
  if (categories.has("news") || categories.has("general")) {
    return "media";
  }
  if (["video", "music", "podcast", "film_tv", "photo", "comic", "anime", "game"]
    .some((key) => categories.has(key))) {
    return "media";
  }
  if (["public", "education", "science"].some((key) => categories.has(key))) {
    return "organization";
  }
  if (categories.has("blog")) {
    return "blog";
  }
  return "other";
}

function platformIdentity(platformKey, platformName, platformChannels, logoReferenceCatalog) {
  const sourceUrls = new Set();
  const logoSourceUrls = new Set();
  const homeCandidates = [];
  const addSourceUrl = (value) => {
    const valid = probableHttpUrl(value);
    if (valid) {
      sourceUrls.add(valid);
    }
  };
  const addHomeCandidate = (value, score) => {
    const homeUrl = platformHomeUrl(value);
    if (homeUrl) {
      homeCandidates.push({ homeUrl, score });
    }
  };
  const addReferenceEntry = (entry, score) => {
    if (!entry) {
      return;
    }
    addHomeCandidate(entry.siteUrl, score);
    const logoSourceUrl = validHttpUrl(entry.image);
    if (logoSourceUrl) {
      logoSourceUrls.add(logoSourceUrl);
    }
  };

  const homeOverride = probableHttpUrl(PLATFORM_HOME_URL_OVERRIDES.get(platformKey));
  if (homeOverride) {
    const parsed = new URL(homeOverride);
    homeCandidates.push({
      homeUrl: `${parsed.protocol}//${parsed.host}/`,
      score: 10_000,
    });
  }
  addReferenceEntry(
    logoReferenceCatalog.byTitle.get(text(platformName).toLocaleLowerCase()),
    8_000,
  );

  for (const channel of platformChannels) {
    const channelSourceUrls = [
      channel.sourceUrl,
      channel.homeUrl,
      ...list(channel.configJson?.sourceCandidates),
    ];
    for (const sourceUrl of channelSourceUrls) {
      addSourceUrl(sourceUrl);
      addReferenceEntry(
        logoReferenceCatalog.bySourceUrl.get(normalizedLookupUrl(sourceUrl)),
        9_000,
      );
    }

    const sourceEvidence = channel.sourceClassification || {};
    for (const evidence of Array.isArray(sourceEvidence.classification?.evidence)
      ? sourceEvidence.classification.evidence
      : []) {
      addSourceUrl(evidence?.url);
      addHomeCandidate(
        evidence?.url,
        text(evidence?.source) === "verified_override" ? 7_000 : 5_000,
      );
    }
    for (const fetched of Array.isArray(sourceEvidence.fetched)
      ? sourceEvidence.fetched
      : []) {
      addSourceUrl(fetched?.url);
      if (Number(fetched?.status || 0) >= 200
          && Number(fetched?.status || 0) < 400
          && text(fetched?.contentType).toLowerCase().includes("html")) {
        addHomeCandidate(fetched?.url, 6_000);
      }
    }
    addHomeCandidate(channel.homeUrl, channel.hotlistEnabled ? 4_500 : 4_000);
    addHomeCandidate(channel.sourceUrl, channel.hotlistEnabled ? 3_500 : 3_000);
    for (const sourceCandidate of list(channel.configJson?.sourceCandidates)) {
      addHomeCandidate(sourceCandidate, 2_000);
    }
  }

  homeCandidates.sort(
    (left, right) => right.score - left.score
      || left.homeUrl.localeCompare(right.homeUrl),
  );
  const selectedHomeUrl = homeCandidates[0]?.homeUrl || "";
  if (selectedHomeUrl) {
    sourceUrls.add(selectedHomeUrl);
  }
  return {
    homeUrl: selectedHomeUrl,
    sourceUrls: [...sourceUrls].sort(),
    logoSourceUrls: [...logoSourceUrls].sort(),
  };
}

function buildPlatforms(channels, platformIds, sourceClassification) {
  const logoReferenceCatalog = loadLogoReferenceCatalog();
  const channelsByPlatform = new Map();
  for (const channel of channels) {
    if (!channelsByPlatform.has(channel.platformKey)) {
      channelsByPlatform.set(channel.platformKey, []);
    }
    channelsByPlatform.get(channel.platformKey).push(channel);
  }
  return [...channelsByPlatform.entries()]
    .sort(([left], [right]) => left.localeCompare(right))
    .map(([platformKey, platformChannels], index) => {
      const categoryWeights = new Map();
      for (const channel of platformChannels) {
        const classification = channel.sourceClassification?.classification || {};
        const weight = text(classification.confidence) === "high" ? 3 : 2;
        for (const categoryKey of list(
          classification.categoryKeys || [classification.categoryKey],
        )) {
          if (!sourceClassification.definitions.has(categoryKey)
              || categoryKey === "pending_review") {
            continue;
          }
          categoryWeights.set(categoryKey, (categoryWeights.get(categoryKey) || 0) + weight);
        }
      }
      const sourceCategoryKeys = [...categoryWeights.entries()]
        .sort((left, right) => right[1] - left[1] || left[0].localeCompare(right[0]))
        .slice(0, 5)
        .map(([key]) => key);
      if (sourceCategoryKeys.length === 0) {
        sourceCategoryKeys.push("pending_review");
      }
      const active = platformChannels.some((channel) => (
        channel.subscriptionCatalogVisible
        || channel.lifecycleStatus === "active"
      ));
      const allDisabled = platformChannels.every((channel) => channel.lifecycleStatus === "disabled");
      const firstChannel = platformChannels[0];
      const region = platformChannels.some((channel) => text(channel.platformRegion) === "国内平台")
        ? "domestic"
        : "international";
      const identity = platformIdentity(
        platformKey,
        text(firstChannel.platformName) || platformKey,
        platformChannels,
        logoReferenceCatalog,
      );
      return {
        id: platformIds.get(platformKey),
        platformKey,
        platformName: text(firstChannel.platformName) || platformKey,
        platformType: platformTypeFromCategories(sourceCategoryKeys),
        sourceCategoryKeys,
        region,
        language: region === "domestic" ? "zh-CN" : "und",
        timezone: region === "domestic" ? "Asia/Shanghai" : "UTC",
        homeUrl: identity.homeUrl,
        sourceUrls: identity.sourceUrls,
        logoSourceUrls: identity.logoSourceUrls,
        lifecycleStatus: active ? "active" : allDisabled ? "disabled" : "paused",
        sortWeight: 10_000 + index,
        meta: {
          generatedCatalog: true,
          workbookHash: firstChannel.meta.workbookHash,
          inventoryChannelCount: platformChannels.reduce(
            (count, channel) => count + channel.inventoryKeys.length,
            0,
          ),
          hotlistChannelCount: platformChannels.filter((channel) => channel.hotlistEnabled).length,
          rssChannelCount: platformChannels.filter((channel) => channel.subscriptionEnabled).length,
          referenceProjects: [...new Set(
            platformChannels.flatMap((channel) => list(channel.meta.referenceProjects)),
          )].sort(),
          sourceClassification: {
            method: "channel_aggregate",
            categoryKeys: sourceCategoryKeys,
            categoryNames: sourceCategoryKeys.map(
              (key) => sourceClassification.definitions.get(key) || "待核验",
            ),
            categoryWeights: Object.fromEntries(categoryWeights),
            sourcePlatformKeys: [...new Set(
              platformChannels.map((channel) => channel.sourcePlatformKey),
            )].sort(),
          },
        },
      };
    });
}

function platformSqlRows(rows) {
  return rows.map((row) => (
    `    (${row.id}::bigint, ${sqlText(row.platformKey)}, ${sqlText(row.platformName)}, `
    + `${sqlText(row.platformType)}, ${sqlText(row.region)}, `
    + `${sqlText(row.language)}, ${sqlText(row.timezone)}, ${sqlText(row.homeUrl || null)}, `
    + `${sqlText(row.lifecycleStatus)}, ${row.sortWeight}, ${sqlJson(row.meta)})`
  )).join(",\n");
}

function channelSqlRows(rows) {
  return rows.map((row) => (
    `    (${row.id}::bigint, ${sqlText(row.platformKey)}, ${sqlText(row.inventoryKey)}, `
    + `${sqlJson(row.inventoryKeys)}, ${sqlJson(row.runtimeChannelIds)}, `
    + `${sqlText(row.channelKey)}, ${sqlText(row.channelName)}, ${sqlText(row.channelDescription)}, `
    + `${sqlText(row.sourceKind)}, ${booleanSql(row.hotlistEnabled)}, `
    + `${booleanSql(row.subscriptionEnabled)}, ${sqlText(row.entryType)}, `
    + `${sqlText(row.templateVersion)}, ${booleanSql(row.subscriptionCatalogVisible)}, `
    + `${booleanSql(row.followable)}, `
    + `${sqlText(row.collectPolicy)}, ${sqlText(row.collectMode)}, ${sqlText(row.adapterCode)}, `
    + `${sqlText(row.authMode)}, ${sqlText(row.sourceUrl || null)}, ${sqlText(row.homeUrl || null)}, `
    + `${sqlJson(row.templateSchemaJson)}, ${sqlText(row.configStatus)}, ${sqlText(row.configHash)}, `
    + `${sqlJson(row.configJson)}, ${row.refreshIntervalSeconds}, ${row.priority}, `
    + `${sqlText(row.lifecycleStatus)}, ${sqlText(row.complianceStatus)}, `
    + `${sqlJson(row.complianceJson)}, ${booleanSql(row.manualRequired)}, `
    + `${sqlText(row.manualRequiredReason)}, ${row.sortWeight}, ${sqlJson(row.meta)})`
  )).join(",\n");
}

function isProductionSeedChannel(channel) {
  const validationStatus = text(channel?.complianceJson?.validationStatus);
  const reasonCode = text(channel?.complianceJson?.reasonCode);
  return ["PASS", "PASS_WITH_FALLBACK"].includes(validationStatus)
    || (reasonCode === "template_instance_parameters_required"
      && text(channel?.entryType) !== "executable_channel");
}

function confidenceSql(value) {
  return {
    high: "0.9500",
    medium: "0.8000",
    low: "0.4000",
  }[text(value)] || "0.4000";
}

function classificationMatchType(classification, categoryKey) {
  const sources = new Set(
    (Array.isArray(classification?.evidence) ? classification.evidence : [])
      .filter((item) => text(item?.categoryKey) === categoryKey)
      .map((item) => text(item?.source)),
  );
  if (sources.has("feed")) {
    return "feed";
  }
  if (sources.has("channel")
      || sources.has("official")
      || sources.has("verified_override")) {
    return "official";
  }
  if (sources.has("search")) {
    return "search";
  }
  return "default";
}

function compactSourceEvidence(sourceEvidence) {
  const classification = sourceEvidence?.classification || {};
  return {
    schemaVersion: "hotspot-source-classification-evidence-v3",
    canonicalPlatformKey: text(sourceEvidence?.canonicalPlatformKey),
    canonicalPlatformName: text(sourceEvidence?.canonicalPlatformName),
    identityReason: text(sourceEvidence?.identityReason),
    categoryKeys: list(classification.categoryKeys || [classification.categoryKey]),
    categoryNames: list(classification.categoryNames || [classification.categoryName]),
    confidence: text(classification.confidence),
    evidence: Array.isArray(classification.evidence)
      ? classification.evidence.slice(0, 12)
      : [],
    fetched: Array.isArray(sourceEvidence?.fetched)
      ? sourceEvidence.fetched.slice(0, 4).map((item) => ({
        url: text(item.url),
        status: Number(item.status || 0),
        contentType: text(item.contentType),
        metadata: text(item.metadata).slice(0, 500),
      }))
      : [],
  };
}

function sourceClassificationSeeds(platforms, channels, sourceClassification) {
  const categoryKeys = new Set(sourceClassification.definitions.keys());
  for (const channel of channels) {
    const keys = list(
      channel.sourceClassification?.classification?.categoryKeys
      || [channel.sourceClassification?.classification?.categoryKey],
    );
    (keys.length > 0 ? keys : ["pending_review"]).forEach((key) => categoryKeys.add(key));
  }
  platforms.flatMap((platform) => platform.sourceCategoryKeys)
    .forEach((key) => categoryKeys.add(key));
  const industryIds = stableIds(categoryKeys, SOURCE_INDUSTRY_ID_BASE);
  const orderedCategoryKeys = [
    ...sourceClassification.definitions.keys(),
    ...[...categoryKeys]
      .filter((key) => !sourceClassification.definitions.has(key))
      .sort(),
  ];
  const industries = orderedCategoryKeys.map((key, index) => ({
    id: industryIds.get(key),
    key,
    name: sourceClassification.definitions.get(key) || "待核验",
    visible: key !== "pending_review",
    sortWeight: key === "pending_review" ? 999_999 : 10_000 + index,
  }));

  const relationKeys = [];
  const relationRows = [];
  for (const channel of channels) {
    const classification = channel.sourceClassification?.classification || {};
    const keys = list(classification.categoryKeys || [classification.categoryKey]);
    const effectiveKeys = keys.length > 0 ? keys : ["pending_review"];
    effectiveKeys.forEach((key, index) => {
      const relationKey = `channel:${channel.id}:${key}`;
      relationKeys.push(relationKey);
      const evidence = compactSourceEvidence(channel.sourceClassification);
      relationRows.push({
        relationKey,
        targetType: "channel",
        targetId: channel.id,
        targetFingerprint: channel.configHash,
        industryId: industryIds.get(key),
        primary: index === 0,
        matchType: key === "pending_review"
          ? "default"
          : classificationMatchType(classification, key),
        confidence: confidenceSql(classification.confidence),
        evidence,
        classifierVersion: "channel-first-evidence-v3",
      });
    });
  }
  for (const platform of platforms) {
    platform.sourceCategoryKeys.forEach((key, index) => {
      const relationKey = `platform:${platform.id}:${key}`;
      relationKeys.push(relationKey);
      relationRows.push({
        relationKey,
        targetType: "platform",
        targetId: platform.id,
        targetFingerprint: sha256(JSON.stringify(platform.meta.sourceClassification)),
        industryId: industryIds.get(key),
        primary: index === 0,
        matchType: key === "pending_review" ? "default" : "aggregate",
        confidence: key === "pending_review" ? "0.4000" : "0.8500",
        evidence: {
          schemaVersion: "hotspot-platform-source-aggregate-v3",
          ...platform.meta.sourceClassification,
        },
        classifierVersion: "channel-first-aggregate-v3",
      });
    });
  }
  const relationIds = stableIds(relationKeys, SOURCE_RELATION_ID_BASE);
  relationRows.forEach((relation) => {
    relation.id = relationIds.get(relation.relationKey);
  });
  return { industries, relations: relationRows };
}

function sourceIndustrySqlRows(rows) {
  return rows.map((row) => (
    `    (${row.id}::bigint, ${sqlText(row.key)}, ${sqlText(row.name)}, `
    + `${booleanSql(row.visible)}, ${row.sortWeight})`
  )).join(",\n");
}

function sourceRelationSqlRows(rows) {
  return rows.map((row) => (
    `    (${row.id}::bigint, ${sqlText(row.targetType)}, ${row.targetId}::bigint, `
    + `${sqlText(row.targetFingerprint)}, ${row.industryId}::bigint, `
    + `${booleanSql(row.primary)}, ${sqlText(row.matchType)}, ${row.confidence}, `
    + `${sqlJson(row.evidence)}, ${sqlText(row.classifierVersion)})`
  )).join(",\n");
}

function buildSql(workbookHash, platforms, channels, sourceClassification) {
  const classificationSeeds = sourceClassificationSeeds(
    platforms,
    channels,
    sourceClassification,
  );
  return `${beginMarker}
-- Generated by tools/hotspot-reference-seed-generator.mjs. Do not edit this block manually.
-- Workbook SHA-256: ${workbookHash}
-- Source inventory: ${EXPECTED_PLATFORM_COUNT} platforms, ${EXPECTED_HOTLIST_COUNT} hotlist records,
--                  ${EXPECTED_RSS_COUNT} RSS records.
-- Production whitelist after strict merge: ${platforms.length} platforms, ${channels.length} channels.
CREATE TEMP TABLE tmp_hotspot_reference_platform_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_platform_name varchar(255),
    f_platform_type varchar(32),
    f_default_region varchar(32),
    f_default_language varchar(32),
    f_default_timezone varchar(64),
    f_home_url text,
    f_lifecycle_status varchar(32),
    f_sort_weight integer,
    f_meta_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_hotspot_reference_platform_seed VALUES
${platformSqlRows(platforms)};

INSERT INTO tb_inspiration_platform (
    f_id, f_platform_key, f_platform_name, f_platform_type,
    f_default_region, f_default_language, f_default_timezone, f_home_url,
    f_alias_json, f_lifecycle_status, f_sort_weight, f_meta_json
)
SELECT
    seed.f_id, seed.f_platform_key, seed.f_platform_name, seed.f_platform_type,
    seed.f_default_region, seed.f_default_language,
    seed.f_default_timezone, seed.f_home_url, '[]'::jsonb,
    seed.f_lifecycle_status, seed.f_sort_weight, seed.f_meta_json
FROM tmp_hotspot_reference_platform_seed seed
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_platform target
    WHERE target.f_platform_key = seed.f_platform_key
      AND target.f_deleted = 0
);

UPDATE tb_inspiration_platform target
SET f_platform_name = seed.f_platform_name,
    f_platform_type = seed.f_platform_type,
    f_default_region = seed.f_default_region,
    f_default_language = seed.f_default_language,
    f_default_timezone = seed.f_default_timezone,
    f_home_url = seed.f_home_url,
    f_lifecycle_status = CASE
        WHEN EXISTS (
             SELECT 1
             FROM tb_inspiration_channel runtime_channel
             WHERE runtime_channel.f_platform_id = target.f_id
               AND runtime_channel.f_hotlist_enabled = true
               AND runtime_channel.f_entry_type = 'executable_channel'
               AND runtime_channel.f_lifecycle_status IN ('active', 'restricted')
               AND runtime_channel.f_config_status = 'ready'
               AND runtime_channel.f_compliance_status = 'allowed'
               AND runtime_channel.f_deleted = 0
         )
            THEN CASE
                WHEN target.f_lifecycle_status = 'restricted' THEN 'restricted'
                ELSE 'active'
            END
        ELSE seed.f_lifecycle_status
    END,
    f_sort_weight = seed.f_sort_weight,
    f_meta_json = target.f_meta_json || seed.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_hotspot_reference_platform_seed seed
WHERE target.f_platform_key = seed.f_platform_key
  AND target.f_deleted = 0;

CREATE TEMP TABLE tmp_hotspot_reference_channel_seed (
    f_id bigint,
    f_platform_key varchar(128),
    f_inventory_key varchar(512),
    f_inventory_keys jsonb,
    f_runtime_channel_ids jsonb,
    f_channel_key varchar(128),
    f_channel_name varchar(255),
    f_channel_description text,
    f_source_kind varchar(32),
    f_hotlist_enabled boolean,
    f_subscription_enabled boolean,
    f_entry_type varchar(32),
    f_template_version varchar(32),
    f_subscription_catalog_visible boolean,
    f_followable boolean,
    f_collect_policy varchar(32),
    f_collect_mode varchar(32),
    f_adapter_code varchar(128),
    f_auth_mode varchar(32),
    f_source_url text,
    f_home_url text,
    f_template_schema_json jsonb,
    f_config_status varchar(32),
    f_config_hash varchar(64),
    f_config_json jsonb,
    f_refresh_interval_seconds integer,
    f_priority integer,
    f_lifecycle_status varchar(32),
    f_compliance_status varchar(32),
    f_compliance_json jsonb,
    f_manual_required boolean,
    f_manual_required_reason varchar(255),
    f_sort_weight integer,
    f_meta_json jsonb
) ON COMMIT DROP;

INSERT INTO tmp_hotspot_reference_channel_seed VALUES
${channelSqlRows(channels)};

CREATE TEMP TABLE tmp_inspiration_source_industry_seed (
    f_id bigint,
    f_industry_key varchar(64),
    f_industry_name varchar(128),
    f_visible boolean,
    f_sort_weight integer
) ON COMMIT DROP;

INSERT INTO tmp_inspiration_source_industry_seed VALUES
${sourceIndustrySqlRows(classificationSeeds.industries)};

INSERT INTO tb_inspiration_industry (
    f_id,
    f_classification_scope,
    f_industry_key,
    f_industry_name,
    f_path_key,
    f_level,
    f_visible,
    f_sort_weight,
    f_lifecycle_status,
    f_description,
    f_meta_json
)
SELECT
    seed.f_id,
    'source',
    seed.f_industry_key,
    seed.f_industry_name,
    seed.f_industry_key,
    1,
    seed.f_visible,
    seed.f_sort_weight,
    'active',
    '基于渠道官方页面、Feed 元数据和联网检索证据形成的来源场景分类。',
    '{"classificationMethod":"channel_first_official_evidence"}'::jsonb
FROM tmp_inspiration_source_industry_seed seed
ON CONFLICT (f_classification_scope, f_industry_key)
WHERE f_deleted = 0
DO UPDATE SET
    f_industry_name = EXCLUDED.f_industry_name,
    f_visible = EXCLUDED.f_visible,
    f_sort_weight = EXCLUDED.f_sort_weight,
    f_lifecycle_status = EXCLUDED.f_lifecycle_status,
    f_description = EXCLUDED.f_description,
    f_meta_json = EXCLUDED.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP;

-- Preserve hand-verified production collectors and attach all matching catalog evidence.
UPDATE tb_inspiration_channel target
SET f_source_kind = CASE
        WHEN target.f_collect_mode IN ('json', 'html', 'rss') THEN target.f_collect_mode
        WHEN target.f_collect_mode = 'adapter'
             AND target.f_adapter_code = 'rss_hotlist_adapter' THEN 'rss'
        ELSE target.f_source_kind
    END,
    f_hotlist_enabled = target.f_hotlist_enabled OR seed.f_hotlist_enabled,
    f_subscription_enabled = (
        CASE
            WHEN target.f_collect_mode IN ('json', 'html', 'rss') THEN target.f_collect_mode
            WHEN target.f_collect_mode = 'adapter'
                 AND target.f_adapter_code = 'rss_hotlist_adapter' THEN 'rss'
            ELSE target.f_source_kind
        END
    ) = 'rss'
        AND (target.f_subscription_enabled OR seed.f_subscription_enabled),
    f_subscription_catalog_visible = (
        CASE
            WHEN target.f_collect_mode IN ('json', 'html', 'rss') THEN target.f_collect_mode
            WHEN target.f_collect_mode = 'adapter'
                 AND target.f_adapter_code = 'rss_hotlist_adapter' THEN 'rss'
            ELSE target.f_source_kind
        END
    ) = 'rss'
        AND (
            target.f_subscription_catalog_visible
            OR seed.f_subscription_catalog_visible
        ),
    f_followable = target.f_followable OR seed.f_followable,
    f_meta_json = target.f_meta_json || seed.f_meta_json,
    f_compliance_json = target.f_compliance_json || seed.f_compliance_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_hotspot_reference_channel_seed seed
WHERE target.f_source_scope = 'system'
  AND target.f_deleted = 0
  AND (
      seed.f_runtime_channel_ids @> jsonb_build_array(target.f_id)
      OR seed.f_inventory_keys ? COALESCE(
          target.f_meta_json ->> 'validationInventoryKey',
          ''
      )
      OR EXISTS (
          SELECT 1
          FROM jsonb_array_elements_text(
              CASE
                  WHEN jsonb_typeof(target.f_meta_json -> 'validationInventoryKeys') = 'array'
                      THEN target.f_meta_json -> 'validationInventoryKeys'
                  ELSE '[]'::jsonb
              END
          ) AS target_inventory_key(value)
          WHERE seed.f_inventory_keys ? target_inventory_key.value
      )
      OR (
          target.f_entry_type = 'executable_channel'
          AND target.f_source_kind = 'rss'
          AND seed.f_entry_type = 'executable_channel'
          AND seed.f_source_kind = 'rss'
          AND target.f_source_url_hash IS NOT NULL
          AND target.f_source_url_hash = CASE
              WHEN seed.f_source_url IS NULL THEN NULL
              ELSE encode(sha256(convert_to(seed.f_source_url, 'UTF8')), 'hex')
          END
      )
  );

-- Refresh generated catalog fields without overwriting hand-verified collectors.
UPDATE tb_inspiration_channel target
SET f_platform_id = platform.f_id,
    f_channel_name = seed.f_channel_name,
    f_channel_description = seed.f_channel_description,
    f_source_kind = seed.f_source_kind,
    f_hotlist_enabled = seed.f_hotlist_enabled,
    f_subscription_enabled = seed.f_subscription_enabled,
    f_entry_type = seed.f_entry_type,
    f_template_version = seed.f_template_version,
    f_subscription_catalog_visible = seed.f_subscription_catalog_visible,
    f_followable = seed.f_followable,
    f_collect_policy = seed.f_collect_policy,
    f_collect_mode = seed.f_collect_mode,
    f_adapter_code = seed.f_adapter_code,
    f_auth_mode = seed.f_auth_mode,
    f_source_url = seed.f_source_url,
    f_source_url_hash = CASE
        WHEN seed.f_source_url IS NULL THEN NULL
        ELSE encode(sha256(convert_to(seed.f_source_url, 'UTF8')), 'hex')
    END,
    f_home_url = seed.f_home_url,
    f_template_schema_json = seed.f_template_schema_json,
    f_config_status = seed.f_config_status,
    f_config_hash = seed.f_config_hash,
    f_config_json = seed.f_config_json,
    f_refresh_interval_seconds = seed.f_refresh_interval_seconds,
    f_priority = seed.f_priority,
    f_lifecycle_status = seed.f_lifecycle_status,
    f_compliance_status = seed.f_compliance_status,
    f_compliance_json = seed.f_compliance_json,
    f_manual_required = seed.f_manual_required,
    f_manual_required_reason = seed.f_manual_required_reason,
    f_sort_weight = seed.f_sort_weight,
    f_meta_json = target.f_meta_json || seed.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_hotspot_reference_channel_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
WHERE target.f_id = seed.f_id
  AND target.f_source_scope = 'system'
  AND target.f_deleted = 0
  AND COALESCE(target.f_meta_json ->> 'generatedCatalog', 'false') = 'true';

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
    f_manual_required_time, f_sort_weight, f_meta_json
)
SELECT
    seed.f_id, 'system', platform.f_id, seed.f_channel_key, seed.f_channel_name,
    seed.f_channel_description, seed.f_source_kind, seed.f_hotlist_enabled,
    seed.f_subscription_enabled, seed.f_entry_type, false, seed.f_template_version,
    seed.f_subscription_catalog_visible, seed.f_followable,
    seed.f_collect_policy, seed.f_collect_mode,
    seed.f_adapter_code, seed.f_auth_mode, seed.f_source_url,
    CASE
        WHEN seed.f_source_url IS NULL THEN NULL
        ELSE encode(sha256(convert_to(seed.f_source_url, 'UTF8')), 'hex')
    END,
    seed.f_home_url, seed.f_template_schema_json, 'inspiration-channel-v1',
    seed.f_config_status, seed.f_config_hash, seed.f_config_json, 'none',
    seed.f_refresh_interval_seconds, seed.f_priority, seed.f_lifecycle_status,
    seed.f_compliance_status, seed.f_compliance_json,
    (CURRENT_TIMESTAMP AT TIME ZONE 'UTC'), seed.f_manual_required,
    seed.f_manual_required_reason,
    CASE
        WHEN seed.f_manual_required THEN CURRENT_TIMESTAMP
        ELSE NULL
    END,
    seed.f_sort_weight, seed.f_meta_json
FROM tmp_hotspot_reference_channel_seed seed
JOIN tb_inspiration_platform platform
  ON platform.f_platform_key = seed.f_platform_key
 AND platform.f_deleted = 0
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_channel target
    WHERE target.f_source_scope = 'system'
      AND target.f_deleted = 0
      AND (
          seed.f_runtime_channel_ids @> jsonb_build_array(target.f_id)
          OR seed.f_inventory_keys ? COALESCE(
              target.f_meta_json ->> 'validationInventoryKey',
              ''
          )
          OR EXISTS (
              SELECT 1
              FROM jsonb_array_elements_text(
                  CASE
                      WHEN jsonb_typeof(target.f_meta_json -> 'validationInventoryKeys') = 'array'
                          THEN target.f_meta_json -> 'validationInventoryKeys'
                      ELSE '[]'::jsonb
                  END
              ) AS target_inventory_key(value)
              WHERE seed.f_inventory_keys ? target_inventory_key.value
          )
          OR (
              target.f_entry_type = 'executable_channel'
              AND target.f_source_kind = 'rss'
              AND seed.f_entry_type = 'executable_channel'
              AND seed.f_source_kind = 'rss'
              AND target.f_source_url_hash IS NOT NULL
              AND target.f_source_url_hash = CASE
                  WHEN seed.f_source_url IS NULL THEN NULL
                  ELSE encode(sha256(convert_to(seed.f_source_url, 'UTF8')), 'hex')
              END
          )
      )
)
ORDER BY seed.f_id;

-- Initialization keeps only verified channels and parameterized RSS templates.
DELETE FROM tb_inspiration_channel target
WHERE target.f_source_scope = 'system'
  AND target.f_deleted = 0
  AND NOT (
      COALESCE(target.f_compliance_json ->> 'validationStatus', '')
          IN ('PASS', 'PASS_WITH_FALLBACK')
      OR (
          COALESCE(target.f_compliance_json ->> 'reasonCode', '')
              = 'template_instance_parameters_required'
          AND target.f_entry_type != 'executable_channel'
      )
  );

-- 雪球产品口径：公共热榜只保留“热帖”，股票行情渠道不参与热点归一化。
UPDATE tb_inspiration_channel channel
SET f_hotlist_enabled = false,
    f_is_primary_hotlist = false,
    f_followable = CASE
        WHEN channel.f_source_kind = 'rss'
             AND channel.f_subscription_enabled = true
            THEN channel.f_followable
        ELSE false
    END,
    f_collect_policy = CASE
        WHEN channel.f_source_kind = 'rss'
             AND channel.f_subscription_enabled = true
             AND channel.f_entry_type = 'executable_channel'
            THEN 'on_follow'
        ELSE 'manual'
    END,
    f_next_collect_time = COALESCE(
        channel.f_next_collect_time,
        CURRENT_TIMESTAMP AT TIME ZONE 'UTC'
    ),
    f_config_json = jsonb_set(
        jsonb_set(
            COALESCE(channel.f_config_json, '{}'::jsonb),
            '{hotlistEnabled}',
            'false'::jsonb,
            true
        ),
        '{hotlistPolicyVersion}',
        '"xueqiu-curated-hotlists-v2"'::jsonb,
        true
    ),
    f_meta_json = COALESCE(channel.f_meta_json, '{}'::jsonb)
        || '{"hotlistPolicyVersion":"xueqiu-curated-hotlists-v2"}'::jsonb,
    f_update_time = CURRENT_TIMESTAMP
FROM tb_inspiration_platform platform
WHERE channel.f_platform_id = platform.f_id
  AND platform.f_platform_key = 'xueqiu'
  AND channel.f_channel_key <> 'xueqiu-hot-posts'
  AND channel.f_deleted = 0
  AND platform.f_deleted = 0;

UPDATE tb_inspiration_channel channel
SET f_source_kind = 'rss',
    f_hotlist_enabled = true,
    f_subscription_enabled = true,
    f_is_primary_hotlist = true,
    f_subscription_catalog_visible = true,
    f_followable = true,
    f_collect_policy = 'always',
    f_collect_mode = 'adapter',
    f_adapter_code = 'rss_hotlist_adapter',
    f_next_collect_time = COALESCE(
        channel.f_next_collect_time,
        CURRENT_TIMESTAMP AT TIME ZONE 'UTC'
    ),
    f_config_json = jsonb_set(
        jsonb_set(
            jsonb_set(
                COALESCE(channel.f_config_json, '{}'::jsonb),
                '{hotlistEnabled}',
                'true'::jsonb,
                true
            ),
            '{subscriptionEnabled}',
            'true'::jsonb,
            true
        ),
        '{hotlistPolicyVersion}',
        '"xueqiu-curated-hotlists-v2"'::jsonb,
        true
    ),
    f_meta_json = COALESCE(channel.f_meta_json, '{}'::jsonb)
        || '{"hotlistPolicyVersion":"xueqiu-curated-hotlists-v2"}'::jsonb,
    f_update_time = CURRENT_TIMESTAMP
FROM tb_inspiration_platform platform
WHERE channel.f_platform_id = platform.f_id
  AND platform.f_platform_key = 'xueqiu'
  AND channel.f_channel_key = 'xueqiu-hot-posts'
  AND channel.f_deleted = 0
  AND platform.f_deleted = 0;

UPDATE tb_inspiration_channel channel
SET f_is_primary_hotlist = false,
    f_update_time = CURRENT_TIMESTAMP
WHERE channel.f_is_primary_hotlist = true
  AND (
      channel.f_hotlist_enabled = false
      OR channel.f_entry_type != 'executable_channel'
      OR channel.f_lifecycle_status NOT IN ('active', 'restricted')
      OR channel.f_config_status != 'ready'
      OR channel.f_compliance_status != 'allowed'
  )
  AND channel.f_deleted = 0;

WITH missing_primary AS (
    SELECT DISTINCT ON (channel.f_platform_id)
        channel.f_id
    FROM tb_inspiration_channel channel
    WHERE channel.f_hotlist_enabled = true
      AND channel.f_entry_type = 'executable_channel'
      AND channel.f_lifecycle_status IN ('active', 'restricted')
      AND channel.f_config_status = 'ready'
      AND channel.f_compliance_status = 'allowed'
      AND channel.f_deleted = 0
      AND NOT EXISTS (
          SELECT 1
          FROM tb_inspiration_channel existing_primary
          WHERE existing_primary.f_platform_id = channel.f_platform_id
            AND existing_primary.f_is_primary_hotlist = true
            AND existing_primary.f_hotlist_enabled = true
            AND existing_primary.f_deleted = 0
      )
    ORDER BY
        channel.f_platform_id,
        CASE WHEN channel.f_lifecycle_status = 'active' THEN 0 ELSE 1 END,
        channel.f_priority,
        channel.f_sort_weight,
        channel.f_channel_key,
        channel.f_id
)
UPDATE tb_inspiration_channel channel
SET f_is_primary_hotlist = true,
    f_update_time = CURRENT_TIMESTAMP
FROM missing_primary selected
WHERE channel.f_id = selected.f_id;

UPDATE tb_inspiration_platform platform
SET f_lifecycle_status = CASE
        WHEN platform.f_lifecycle_status = 'restricted' THEN 'restricted'
        ELSE 'active'
    END,
    f_update_time = CURRENT_TIMESTAMP
WHERE platform.f_deleted = 0
  AND EXISTS (
      SELECT 1
      FROM tb_inspiration_channel channel
      WHERE channel.f_platform_id = platform.f_id
        AND channel.f_hotlist_enabled = true
        AND channel.f_entry_type = 'executable_channel'
        AND channel.f_lifecycle_status IN ('active', 'restricted')
        AND channel.f_config_status = 'ready'
        AND channel.f_compliance_status = 'allowed'
        AND channel.f_deleted = 0
  );

DELETE FROM tb_inspiration_platform platform
WHERE platform.f_deleted = 0
  AND NOT EXISTS (
      SELECT 1
      FROM tb_inspiration_channel channel
      WHERE channel.f_platform_id = platform.f_id
        AND channel.f_deleted = 0
  );

DELETE FROM tb_inspiration_industry_relation relation
WHERE relation.f_target_type IN ('platform', 'channel')
  AND relation.f_match_type <> 'manual';

CREATE TEMP TABLE tmp_inspiration_source_relation_seed (
    f_id bigint,
    f_target_type varchar(32),
    f_target_id bigint,
    f_target_fingerprint varchar(64),
    f_industry_id bigint,
    f_is_primary boolean,
    f_match_type varchar(32),
    f_confidence numeric(8, 4),
    f_evidence_json jsonb,
    f_classifier_version varchar(64)
) ON COMMIT DROP;

INSERT INTO tmp_inspiration_source_relation_seed VALUES
${sourceRelationSqlRows(classificationSeeds.relations)};

CREATE TEMP TABLE tmp_inspiration_source_target_seed (
    f_target_type varchar(32),
    f_seed_target_id bigint,
    f_actual_target_id bigint,
    PRIMARY KEY (f_target_type, f_seed_target_id)
) ON COMMIT DROP;

INSERT INTO tmp_inspiration_source_target_seed
SELECT
    'platform',
    seed.f_id,
    target.f_id
FROM tmp_hotspot_reference_platform_seed seed
JOIN tb_inspiration_platform target
  ON target.f_platform_key = seed.f_platform_key
 AND target.f_deleted = 0;

INSERT INTO tmp_inspiration_source_target_seed
SELECT
    'channel',
    seed.f_id,
    target.f_id
FROM tmp_hotspot_reference_channel_seed seed
JOIN tb_inspiration_channel target
  ON target.f_id = seed.f_id
 AND target.f_source_scope = 'system'
 AND target.f_deleted = 0;

-- Only hand-maintained collectors need evidence-based ID resolution.
INSERT INTO tmp_inspiration_source_target_seed
SELECT
    'channel',
    seed.f_id,
    resolved.f_id
FROM tmp_hotspot_reference_channel_seed seed
JOIN LATERAL (
    SELECT target.f_id
    FROM tb_inspiration_channel target
    WHERE target.f_source_scope = 'system'
      AND target.f_deleted = 0
      AND (
          target.f_id = seed.f_id
          OR seed.f_runtime_channel_ids @> jsonb_build_array(target.f_id)
          OR seed.f_inventory_keys ? COALESCE(
              target.f_meta_json ->> 'validationInventoryKey',
              ''
          )
          OR EXISTS (
              SELECT 1
              FROM jsonb_array_elements_text(
                  CASE
                      WHEN jsonb_typeof(target.f_meta_json -> 'validationInventoryKeys') = 'array'
                          THEN target.f_meta_json -> 'validationInventoryKeys'
                      ELSE '[]'::jsonb
                  END
              ) AS target_inventory_key(value)
              WHERE seed.f_inventory_keys ? target_inventory_key.value
          )
          OR (
              target.f_entry_type = 'executable_channel'
              AND target.f_source_kind = 'rss'
              AND seed.f_entry_type = 'executable_channel'
              AND seed.f_source_kind = 'rss'
              AND target.f_source_url_hash IS NOT NULL
              AND target.f_source_url_hash = CASE
                  WHEN seed.f_source_url IS NULL THEN NULL
                  ELSE encode(sha256(convert_to(seed.f_source_url, 'UTF8')), 'hex')
              END
          )
      )
    ORDER BY
        target.f_id
    LIMIT 1
) resolved ON true
WHERE NOT EXISTS (
    SELECT 1
    FROM tmp_inspiration_source_target_seed mapped
    WHERE mapped.f_target_type = 'channel'
      AND mapped.f_seed_target_id = seed.f_id
);

DO $$
DECLARE
    expected_target_count bigint;
    resolved_target_count bigint;
BEGIN
    SELECT
        (SELECT count(*) FROM tmp_hotspot_reference_platform_seed)
        + (SELECT count(*) FROM tmp_hotspot_reference_channel_seed)
    INTO expected_target_count;
    SELECT count(*)
    INTO resolved_target_count
    FROM tmp_inspiration_source_target_seed;
    IF resolved_target_count <> expected_target_count THEN
        RAISE EXCEPTION
            'Source classification target mapping incomplete: expected %, resolved %',
            expected_target_count,
            resolved_target_count;
    END IF;
END;
$$;

INSERT INTO tb_inspiration_industry_relation (
    f_id,
    f_target_type,
    f_target_id,
    f_target_fingerprint,
    f_industry_id,
    f_is_primary,
    f_match_type,
    f_confidence,
    f_evidence_json,
    f_classifier_version,
    f_industry_profile_id,
    f_correction_reason
)
SELECT
    seed.f_id,
    seed.f_target_type,
    target.f_actual_target_id,
    seed.f_target_fingerprint,
    seed.f_industry_id,
    seed.f_is_primary,
    seed.f_match_type,
    seed.f_confidence,
    seed.f_evidence_json,
    seed.f_classifier_version,
    1101000000003603::bigint,
    'none'
FROM tmp_inspiration_source_relation_seed seed
JOIN tmp_inspiration_source_target_seed target
  ON target.f_target_type = seed.f_target_type
 AND target.f_seed_target_id = seed.f_target_id
JOIN tb_inspiration_industry industry
  ON industry.f_id = seed.f_industry_id
 AND industry.f_classification_scope = 'source'
 AND industry.f_deleted = 0
WHERE NOT EXISTS (
    SELECT 1
    FROM tb_inspiration_industry_relation existing
    WHERE existing.f_target_type = seed.f_target_type
      AND existing.f_target_id = target.f_actual_target_id
      AND existing.f_match_type = 'manual'
      AND existing.f_deleted = 0
);
${endMarker}`;
}

function replaceGeneratedBlock(source, generated) {
  const start = source.indexOf(beginMarker);
  const end = source.indexOf(endMarker);
  if (start >= 0 && end >= start) {
    return `${source.slice(0, start)}${generated}${source.slice(end + endMarker.length)}`;
  }
  return `${source.trimEnd()}\n\n${generated}\n`;
}

function channelOnlyGeneratedSql(generated) {
  const industryStart = generated.indexOf(
    "CREATE TEMP TABLE tmp_inspiration_source_industry_seed (",
  );
  const collectorStart = generated.indexOf(
    "-- Preserve hand-verified production collectors",
    industryStart,
  );
  if (industryStart < 0 || collectorStart < 0) {
    throw new Error("Cannot isolate source industry initialization from channel catalog");
  }
  let result = `${generated.slice(0, industryStart)}${generated.slice(collectorStart)}`;

  const relationStart = result.indexOf(
    "DELETE FROM tb_inspiration_industry_relation relation",
  );
  if (relationStart < 0) {
    throw new Error("Cannot isolate source industry relations from channel catalog");
  }
  result = `${result.slice(0, relationStart).trimEnd()}\n${endMarker}`;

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

function removeLegacyPlatformCategoryColumn(source) {
  const firstPlatformInsert = source.indexOf("INSERT INTO tb_inspiration_platform (");
  const firstChannelInsert = source.indexOf("INSERT INTO tb_inspiration_channel (");
  if (firstPlatformInsert < 0 || firstChannelInsert <= firstPlatformInsert) {
    return source;
  }
  const prefix = source.slice(0, firstPlatformInsert);
  const platformSeed = source.slice(firstPlatformInsert, firstChannelInsert)
    .replace(/^\s{4}f_subscription_type_keys,\n/gmu, "")
    .replace(/^\s{8}'\[[^\n]*\]'::jsonb,\n/gmu, "");
  return `${prefix}${platformSeed}${source.slice(firstChannelInsert)}`;
}

if (!fs.existsSync(workbookPath)) {
  throw new Error(`Workbook not found: ${workbookPath}`);
}
const workbookHash = sha256(fs.readFileSync(workbookPath));
const verificationDir = path.join(verificationRoot, workbookHash);
const verificationPath = path.join(verificationDir, "channel-verification.jsonl");
const summaryPath = path.join(verificationDir, "channel-verification-summary.json");
if (!fs.existsSync(verificationPath) || !fs.existsSync(summaryPath)) {
  throw new Error(`Verification evidence not found for workbook hash ${workbookHash}`);
}

const summary = readJson(summaryPath);
const records = readJsonLines(verificationPath);
const inventory = summary.inventory || {};
if (summary.workbook?.sha256 !== workbookHash) {
  throw new Error("Verification summary workbook hash mismatch");
}
if (inventory.platformCount !== EXPECTED_PLATFORM_COUNT
    || inventory.hotlistChannelCount !== EXPECTED_HOTLIST_COUNT
    || inventory.rssChannelCount !== EXPECTED_RSS_COUNT
    || inventory.totalChannelCount !== EXPECTED_INVENTORY_COUNT) {
  throw new Error(`Unexpected verification inventory counts: ${JSON.stringify(inventory)}`);
}
if (records.length !== EXPECTED_INVENTORY_COUNT) {
  throw new Error(`Expected ${EXPECTED_INVENTORY_COUNT} verification rows, received ${records.length}`);
}

const inventoryKeys = new Set();
for (const record of records) {
  if (record.workbookHash !== workbookHash) {
    throw new Error(`Workbook hash mismatch for inventory key ${record.inventoryKey}`);
  }
  if (!text(record.inventoryKey) || !text(record.platformKey) || !text(record.channelKey)) {
    throw new Error(`Incomplete catalog identity: ${JSON.stringify(record)}`);
  }
  if (inventoryKeys.has(record.inventoryKey)) {
    throw new Error(`Duplicate inventory key: ${record.inventoryKey}`);
  }
  inventoryKeys.add(record.inventoryKey);
}

const sourcePlatformKeys = new Set(records.map((record) => text(record.platformKey)));
if (sourcePlatformKeys.size !== EXPECTED_PLATFORM_COUNT) {
  throw new Error(`Expected ${EXPECTED_PLATFORM_COUNT} platforms, received ${sourcePlatformKeys.size}`);
}
const channelGroups = buildChannelGroups(records);
const channelGroupKeys = channelGroups.map((groupRecords) => (
  groupRecords.map((record) => record.inventoryKey).join("|")
));
const channelIds = stableIds(channelGroupKeys, CHANNEL_ID_BASE);
const sourceClassification = loadSourceClassification();
const allChannels = buildChannels(channelGroups, channelIds, sourceClassification);
const channels = allChannels.filter(isProductionSeedChannel);
const missingSourceEvidence = channels.filter(
  (channel) => !channel.sourceClassification,
);
if (missingSourceEvidence.length > 0) {
  throw new Error(
    `Missing source classification evidence for ${missingSourceEvidence.length} retained channels: `
    + missingSourceEvidence
      .slice(0, 20)
      .map((channel) => (
        `${channel.id}:${channel.platformKey}:${channel.channelKey}:`
        + `[${channel.inventoryKeys.join("|")}]`
      ))
      .join(", "),
  );
}
if (sourceClassification.channels.size < channels.length) {
  throw new Error(
    `Source classification channel count is incomplete: `
    + `${sourceClassification.channels.size} < ${channels.length}`,
  );
}
const platformKeys = new Set(channels.map((channel) => channel.platformKey));
const platformIds = stableIds(platformKeys, PLATFORM_ID_BASE);
const platforms = buildPlatforms(channels, platformIds, sourceClassification);
const logoInventory = platformLogoInventory(platforms, workbookHash);
if (exportPlatformLogoInventory) {
  fs.writeFileSync(
    platformLogoInventoryPath,
    `${JSON.stringify(logoInventory, null, 2)}\n`,
  );
  console.log(JSON.stringify({
    exportedPlatformLogoInventory: true,
    platformCount: logoInventory.platformCount,
    resolvedHostCount: logoInventory.platforms.filter(
      (platform) => platform.resolvedHost,
    ).length,
    inventoryPath: platformLogoInventoryPath,
  }, null, 2));
  process.exit(0);
}
const inputHotlistRecords = records.filter(
  (record) => text(record.channelKind) === "hotlist",
).length;
const inputRssRecords = records.filter(
  (record) => text(record.channelKind) === "rss",
).length;
const hotlistCapabilityChannels = channels.filter((channel) => channel.hotlistEnabled).length;
const subscriptionCapabilityChannels = channels.filter(
  (channel) => channel.subscriptionEnabled,
).length;
const dualCapabilityChannels = channels.filter(
  (channel) => channel.hotlistEnabled && channel.subscriptionEnabled,
).length;
const groupedInventoryCount = allChannels.reduce(
  (count, channel) => count + channel.inventoryKeys.length,
  0,
);
if (inputHotlistRecords !== EXPECTED_HOTLIST_COUNT
    || inputRssRecords !== EXPECTED_RSS_COUNT
    || groupedInventoryCount !== EXPECTED_INVENTORY_COUNT
    || platforms.length !== platformKeys.size
    || channels.length <= 0
    || channels.length > allChannels.length
    || channels.some((channel) => !isProductionSeedChannel(channel))
    || hotlistCapabilityChannels <= 0
    || subscriptionCapabilityChannels <= 0) {
  throw new Error(
    `Unexpected production seed counts: platforms=${platforms.length}, `
    + `inputHotlist=${inputHotlistRecords}, inputRss=${inputRssRecords}, `
    + `allUniqueChannels=${allChannels.length}, retainedChannels=${channels.length}, `
    + `groupedInventory=${groupedInventoryCount}, `
    + `hotlistCapability=${hotlistCapabilityChannels}, `
    + `subscriptionCapability=${subscriptionCapabilityChannels}, `
    + `dualCapability=${dualCapabilityChannels}`,
  );
}

const generated = channelOnlyGeneratedSql(buildSql(
  workbookHash,
  platforms,
  channels,
  sourceClassification,
));
const currentSql = fs.readFileSync(referenceCompilerSqlPath, "utf8");
const nextSql = replaceGeneratedBlock(
  removeLegacyPlatformCategoryColumn(currentSql),
  generated,
);
if (checkOnly) {
  if (currentSql !== nextSql) {
    console.error("Hotspot reference seed output is stale. Run node tools/hotspot-reference-seed-generator.mjs");
    process.exit(1);
  }
} else {
  fs.writeFileSync(referenceCompilerSqlPath, nextSql);
}

const statusCounts = Object.fromEntries(
  [...records.reduce((counts, record) => {
    counts.set(record.status, (counts.get(record.status) || 0) + 1);
    return counts;
  }, new Map()).entries()].sort(([left], [right]) => left.localeCompare(right)),
);
const retainedStatusCounts = Object.fromEntries(
  [...channels.reduce((counts, channel) => {
    const status = text(channel.complianceJson?.validationStatus);
    counts.set(status, (counts.get(status) || 0) + 1);
    return counts;
  }, new Map()).entries()].sort(([left], [right]) => left.localeCompare(right)),
);
console.log(JSON.stringify({
  checkOnly,
  workbookHash,
  platformSeeds: platforms.length,
  inputHotlistRecords,
  inputRssRecords,
  allUniqueChannels: allChannels.length,
  uniqueChannelSeeds: channels.length,
  hotlistCapabilityChannels,
  subscriptionCapabilityChannels,
  dualCapabilityChannels,
  sourceStatusCounts: statusCounts,
  retainedStatusCounts,
}, null, 2));
