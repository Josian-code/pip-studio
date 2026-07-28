#!/usr/bin/env node

import fs from "node:fs";
import path from "node:path";
import { createRequire } from "node:module";

const args = Object.fromEntries(
  process.argv.slice(2).map((arg) => {
    const [key, ...value] = arg.replace(/^--/, "").split("=");
    return [key, value.join("=") || true];
  }),
);

const referenceRoot = String(args.referenceRoot || "/Users/burningice/Desktop/热点");
const outputDir = path.resolve(
  String(args.outputDir || "tools/.cache/hotspot-reference-coverage"),
);
const moduleRoot = String(
  args.moduleRoot || process.env.HOTSPOT_AUDIT_MODULE_ROOT || "/tmp/hotspot-reference-audit",
);
const currentChannelsFile = String(
  args.currentChannels || "/tmp/current-hotspot-channels.ndjson",
);
const currentPlatformsFile = String(
  args.currentPlatforms || "/tmp/current-hotspot-platforms.ndjson",
);
const foloTrendingFile = String(args.foloTrending || "/tmp/folo-trending.json");

const requireFromAuditModules = createRequire(path.join(moduleRoot, "package.json"));
const ts = requireFromAuditModules("typescript");
const PhpParser = requireFromAuditModules("php-parser");
const YAML = requireFromAuditModules("yaml");

const records = [];
const institutionalRecords = [];

const readText = (file) => fs.readFileSync(file, "utf8");
const readJson = (file) => JSON.parse(readText(file));
const requireInput = (file, label) => {
  if (!fs.existsSync(file)) {
    throw new Error(`${label} does not exist: ${file}`);
  }
};
const walk = (dir, accept) => {
  const result = [];
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    const file = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      result.push(...walk(file, accept));
    } else if (accept(file)) {
      result.push(file);
    }
  }
  return result;
};

const slug = (value) =>
  String(value || "")
    .normalize("NFKC")
    .toLowerCase()
    .replace(/^https?:\/\//, "")
    .replace(/^www\./, "")
    .replace(/[^a-z0-9\u3400-\u9fff]+/g, "-")
    .replace(/^-+|-+$/g, "")
    .slice(0, 180);

const compact = (value) =>
  String(value || "")
    .normalize("NFKC")
    .toLowerCase()
    .replace(/[^a-z0-9\u3400-\u9fff]+/g, "");

const universityKeyOverrides = new Set([
  "cupl",
  "collegedefrance",
  "harvard",
  "harvardhealthblog",
  "isct",
  "mit",
  "oup",
  "stanford",
  "uchicago",
]);

const universityCategoryExceptions = new Set([
  "cags",
  "cas",
  "sass",
]);

const universityDomainExceptions = new Set([
  "academia",
  "astrophysicsdatasystem",
  "neea",
  "shmeea",
]);

const governmentKeyOverrides = new Set([
  "12371",
  "81",
  "acpaa",
  "apod-nasa-gov",
  "astrophysicsdatasystem",
  "cahkms",
  "cags",
  "cas",
  "catti",
  "cdi",
  "cfmmc",
  "chinadegrees",
  "chnmuseum",
  "chsi",
  "cma",
  "cmde",
  "cneb",
  "consumer",
  "cpta",
  "earthquake",
  "fda",
  "gc-ca",
  "go",
  "grainoil",
  "hko",
  "hongkong",
  "hunanpea",
  "icac",
  "mhlw",
  "mohw",
  "nasa",
  "nasaapod",
  "ncc-cma",
  "ncpssd",
  "neea",
  "nifd",
  "nlc",
  "nmc",
  "nyc",
  "ornl",
  "parliament",
  "parliament-uk",
  "pubmed",
  "ruankao",
  "samrdprc",
  "sass",
  "sdzk",
  "shmeea",
  "ssm",
  "stockfilings",
  "tingshuitz",
  "txks",
  "verfghbw",
  "whitehouse",
  "who",
]);

const isUniversityRecord = (record) => {
  const key = slug(record.platformKey || record.referenceKey || record.platformName);
  const name = String(record.platformName || "");
  const categories = record.categories || [];
  const isChineseUniversity =
    name.includes("大学") ||
    (name.includes("学院") &&
      !name.includes("科学院") &&
      !name.includes("研究院") &&
      !name.includes("考试院"));
  const isNamedUniversity =
    isChineseUniversity ||
    /\b(university|college)\b/i.test(name) ||
    /\b(universit[aäéà]|universidad)\b/i.test(name);
  const isUniversityCategory =
    categories.includes("university") && !universityCategoryExceptions.has(key);
  const source = String(record.sourceUrl || "");
  const isEducationDomain =
    /(^|[./])[^/\s]*\.edu(?:\.cn)?(?:[/:]|$)/i.test(source) &&
    !universityDomainExceptions.has(key);
  return (
    universityKeyOverrides.has(key) ||
    isNamedUniversity ||
    isUniversityCategory ||
    isEducationDomain
  );
};

const isGovernmentRecord = (record) => {
  const key = slug(record.platformKey || record.referenceKey || record.platformName);
  const referenceKey = slug(record.referenceKey);
  const categories = record.categories || [];
  const source = String(record.sourceUrl || "");
  const isGovernmentDomain =
    /(^|[./])(?:[^/\s]*\.)?gov(?:\.[a-z]{2,})?(?:[/:]|$)/i.test(source) ||
    /(^|[./])(?:[^/\s]*\.)?go\.[a-z]{2,}(?:[/:]|$)/i.test(source) ||
    /(^|[./])(?:[^/\s]*\.)?gc\.ca(?:[/:]|$)/i.test(source);
  return (
    key.startsWith("gov-") ||
    referenceKey.startsWith("gov-") ||
    categories.includes("government") ||
    isGovernmentDomain ||
    governmentKeyOverrides.has(key)
  );
};

const addRecord = (record) => {
  const institutionTypes = [
    ...(isUniversityRecord(record) ? ["university"] : []),
    ...(isGovernmentRecord(record) ? ["government"] : []),
  ];
  const normalized = {
    referenceProject: record.referenceProject,
    referenceType: record.referenceType || "fixed",
    referenceKey: String(record.referenceKey || ""),
    platformKey: slug(record.platformKey || record.referenceKey || record.platformName),
    platformName: String(record.platformName || record.platformKey || record.referenceKey || ""),
    channelKey: slug(record.channelKey || record.referenceKey || record.channelName),
    channelName: String(record.channelName || record.referenceKey || ""),
    route: record.route || "",
    sourceUrl: record.sourceUrl || "",
    parameters: [...new Set(record.parameters || [])].sort(),
    parameterSchemaJson: JSON.stringify(record.parameterSchema || {}),
    aliases: [...new Set(record.aliases || [])].sort(),
    categories: [...new Set(record.categories || [])].sort(),
    language: record.language || "",
    nsfw: Boolean(record.nsfw),
    enabled: record.enabled !== false,
    sourceFile: record.sourceFile || "",
    notes: record.notes || "",
    institutionTypes,
  };
  normalized.catalogId = `${normalized.referenceProject}:${normalized.referenceKey || normalized.channelKey}`;
  records.push(normalized);
  if (institutionTypes.length) {
    institutionalRecords.push({
      institutionTypes,
      referenceProject: normalized.referenceProject,
      referenceKey: normalized.referenceKey,
      platformKey: normalized.platformKey,
      platformName: normalized.platformName,
      channelName: normalized.channelName,
      route: normalized.route,
      sourceUrl: normalized.sourceUrl,
      categories: normalized.categories,
      sourceFile: normalized.sourceFile,
    });
  }
};

requireInput(referenceRoot, "Reference project root");
requireInput(currentChannelsFile, "Current channel snapshot");
requireInput(currentPlatformsFile, "Current platform snapshot");

const currentChannels = readText(currentChannelsFile)
  .trim()
  .split(/\r?\n/)
  .filter(Boolean)
  .map((line) => JSON.parse(line));
const currentPlatforms = readText(currentPlatformsFile)
  .trim()
  .split(/\r?\n/)
  .filter(Boolean)
  .map((line) => JSON.parse(line));
if (!currentChannels.length || !currentPlatforms.length) {
  throw new Error(
    `Current database snapshots must not be empty: channels=${currentChannels.length}, platforms=${currentPlatforms.length}`,
  );
}
const currentPlatformKeys = new Set(
  currentPlatforms.map((platform) => slug(platform.platformKey)),
);

for (const item of currentChannels) {
  try {
    item.config = JSON.parse(item.configJson || "{}");
  } catch {
    item.config = {};
  }
  item.searchText = compact(
    [
      item.platformKey,
      item.channelKey,
      item.channelName,
      item.homeUrl,
      item.configJson,
    ].join(" "),
  );
}

const currentByChannelKey = new Map(currentChannels.map((item) => [item.channelKey, item]));
const currentByPlatform = new Map();
for (const item of currentChannels) {
  const key = slug(item.platformKey);
  if (!currentByPlatform.has(key)) currentByPlatform.set(key, []);
  currentByPlatform.get(key).push(item);
}

const currentSubscriptionOverrides = new Set([
  "36kr-quick",
  "baidu-baike-history",
  "caixin-latest",
  "cankaoxiaoxi-china",
  "cankaoxiaoxi-viewpoint",
  "cankaoxiaoxi-world",
  "cls-depth",
  "cls-telegraph",
  "dongqiudi-headline",
  "douban-book-latest",
  "espn-nba-news",
  "espn-nfl-news",
  "espn-soccer-news",
  "fastbull-express",
  "fastbull-news",
  "gameres-latest",
  "geekpark-latest",
  "gelonghui-finance",
  "ithome-xijiayi",
  "jandan-hot",
  "jin10-news",
  "kaopu-news",
  "kr36-ai",
  "ld246-play",
  "lol-news",
  "miyoushe-genshin-news",
  "miyoushe-honkai-news",
  "miyoushe-starrail-news",
  "mktnews-flash",
  "nmc-weather-alarm",
  "sputniknewscn",
  "technode-latest",
  "tonghuashun-finance",
  "v2ex-share",
  "wallstreetcn-news",
  "wallstreetcn-quick",
  "yicai-headline",
  "yystv-latest",
  "zaobao-realtime",
  "zhihu-daily-latest",
]);

const currentHotlistOverrides = new Set([
  "aihot-all",
  "hacker-news",
  "linuxdo-hot",
  "lobsters-rss",
]);

const rankingSignalPattern =
  /(?:^|[\s/_-])(hot|popular|rank|ranking|trending|top|frontpage|front-page|leaderboard|chart|most-read|most-viewed|most-popular)(?:$|[\s/_-])|热榜|热搜|热门|排行|榜单|飙升榜|人气榜|热议|热帖|热文|趋势榜|排行榜/iu;
const personalizedReferencePattern =
  /personal|个人|用户|博主|up\s*主|关注|我的|\/user\/|\/people\/|\/author\/|:uid|:userid|:user\b|\buser\b/iu;
const referenceSubscriptionOverrides = new Set([
  "RSS-Bridge:HashnodeBridge:default",
  "RSSHub:163:/music/user/playrecords/:uid/:type?",
  "RSSHub:spotify:/top/artists",
  "RSSHub:spotify:/top/tracks",
]);

const hasRankingSignal = (...values) =>
  rankingSignalPattern.test(values.filter(Boolean).join(" "));

const templateEntryType = ({ referenceProjects = [], route = "", routes = [], parameters = [] }) => {
  if (referenceProjects.includes("RSS-Bridge")) return "bridge_template";
  const searchable = [route, ...routes, ...parameters].join(" ");
  return personalizedReferencePattern.test(searchable)
    ? "account_template"
    : "route_template";
};

const classifyCurrentChannel = (item) => {
  if (currentSubscriptionOverrides.has(item.channelKey)) {
    return {
      targetSurface: "subscription",
      contentSemantic: "feed",
      targetBoardSemantic: "feed",
      collectPolicy: "on_subscribed",
      subscribable: true,
      importAction: "move_to_subscription",
      importReason: "当前来源按发布时间或编辑顺序输出，没有稳定榜单排名语义",
      classificationConfidence: "high",
    };
  }
  if (currentHotlistOverrides.has(item.channelKey)) {
    return {
      targetSurface: "hotlist",
      contentSemantic: "ranking",
      targetBoardSemantic:
        item.boardSemantic === "feed" || item.boardSemantic === "search"
          ? "rank"
          : item.boardSemantic || "rank",
      collectPolicy: "always",
      subscribable: false,
      importAction: "keep_hotlist",
      importReason: "来源明确提供热门、Front Page 或 Top 排序语义",
      classificationConfidence: "high",
    };
  }
  if (item.collectMode === "rss") {
    return {
      targetSurface: "subscription",
      contentSemantic: "feed",
      targetBoardSemantic: "feed",
      collectPolicy: "on_subscribed",
      subscribable: true,
      importAction: "move_to_subscription",
      importReason: "RSS/Atom 仅提供发布时间信息，未发现稳定排名证据",
      classificationConfidence: "high",
    };
  }
  if (
    hasRankingSignal(
      item.channelKey,
      item.channelName,
      item.boardSemantic === "rank" || item.boardSemantic === "search"
        ? item.boardSemantic
        : "",
    )
  ) {
    return {
      targetSurface: "hotlist",
      contentSemantic: "ranking",
      targetBoardSemantic: item.boardSemantic || "rank",
      collectPolicy: "always",
      subscribable: false,
      importAction: "keep_hotlist",
      importReason: "渠道名称、榜单类型或现有配置包含明确热门、排行或热搜语义",
      classificationConfidence: "high",
    };
  }
  return {
    targetSurface: "subscription",
    contentSemantic: "feed",
    targetBoardSemantic: "feed",
    collectPolicy: "on_subscribed",
    subscribable: true,
    importAction: "move_to_subscription",
    importReason: "渠道输出资讯流但没有稳定排名证据，不能继续伪装为热榜",
    classificationConfidence: "medium",
  };
};

for (const item of currentChannels) {
  Object.assign(item, classifyCurrentChannel(item));
  item.targetHotlistVisible = item.targetSurface === "hotlist";
}
const currentPlatformCoverage = currentPlatforms
  .map((platform) => {
    const channels = currentChannels.filter(
      (channel) => channel.platformKey === platform.platformKey,
    );
    const hotlistChannelCount = channels.filter(
      (channel) => channel.targetSurface === "hotlist",
    ).length;
    const subscriptionChannelCount = channels.filter(
      (channel) => channel.targetSurface === "subscription",
    ).length;
    const disabledChannelCount = channels.filter(
      (channel) => channel.targetSurface === "disabled",
    ).length;
    const targetSurfaces = [
      hotlistChannelCount ? "hotlist" : "",
      subscriptionChannelCount ? "subscription" : "",
      disabledChannelCount ? "disabled" : "",
    ].filter(Boolean);
    return {
      platformKey: platform.platformKey,
      platformName: platform.platformName,
      platformType: platform.platformType || "",
      lifecycleStatus: platform.lifecycleStatus,
      channelCount: channels.length,
      hotlistChannelCount,
      subscriptionChannelCount,
      disabledChannelCount,
      rssChannelCount: channels.filter((channel) => channel.collectMode === "rss").length,
      jsonChannelCount: channels.filter((channel) => channel.collectMode === "json").length,
      htmlChannelCount: channels.filter((channel) => channel.collectMode === "html").length,
      adapterChannelCount: channels.filter(
        (channel) => channel.collectMode === "adapter",
      ).length,
      targetSurfaces,
      platformRole:
        hotlistChannelCount && subscriptionChannelCount
          ? "mixed"
          : hotlistChannelCount
            ? "hotlist_only"
            : subscriptionChannelCount
              ? "subscription_only"
              : disabledChannelCount
                ? "disabled_only"
                : "no_channel",
      channelKeys: channels.map((channel) => channel.channelKey).sort(),
    };
  })
  .sort((a, b) => a.platformKey.localeCompare(b.platformKey));

const platformAliases = new Map(
  Object.entries({
    "_36kr": "36kr",
    "36ke": "36kr",
    "51-cto": "51cto",
    "_51cto": "51cto",
    "baidutieba": "tieba",
    "bd-tv": "baidu",
    "b-hot-search": "bilibili",
    "b-hot-video": "bilibili",
    "b-rank": "bilibili",
    "cls-telegraph": "cls",
    "dcd-hot": "dongchedi",
    "dcd-news": "dongchedi",
    "douban-movic": "douban-movie",
    "hello-github": "hellogithub",
    "history": "baidu-baike",
    "history-today": "baidu-baike",
    "hotstock": "xueqiu",
    "jqka": "tonghuashun",
    "netease": "netease-news",
    "pcbeta-windows": "pcbeta",
    "pengpai": "thepaper",
    "qq": "qq-news",
    "qqnews": "qq-news",
    "tencent": "tencent-news",
    "wynews": "netease-news",
    "zhihuday": "zhihu-daily",
  }).map(([key, value]) => [slug(key), slug(value)]),
);

for (const platform of currentPlatforms) {
  platformAliases.set(slug(platform.platformName), slug(platform.platformKey));
  platformAliases.set(slug(platform.platformKey), slug(platform.platformKey));
}

const normalizePlatformAlias = (value) => {
  const key = slug(value);
  if (key.startsWith("hupu-")) return "hupu";
  if (key.startsWith("stock-")) return "xueqiu";
  if (key.startsWith("autohome-")) return "autohome";
  if (key.startsWith("dcd-")) return "dongchedi";
  if (key.startsWith("b-hot-") || key === "b-rank") return "bilibili";
  return platformAliases.get(key) || key;
};

const knownCoreMissing = new Set([
  "TrendRadar:yahoo-finance",
  "Next-Daily-Hot:dongchedi",
  "What-Happen:fishpi",
  "What-Happen:bd_tv",
  "What-Happen:kugou",
  "What-Happen:qq_music",
  "What-Happen:hupu_lol",
  "What-Happen:hupu_fifa",
  "What-Happen:hupu_nba",
  "What-Happen:hupu_cba",
  "What-Happen:hupu_csl",
  "What-Happen:hupu_valorant",
  "What-Happen:hupu_sports",
  "What-Happen:hupu_kog",
  "What-Happen:dcd_news",
  "What-Happen:dcd_hot",
  "What-Happen:autohome",
  "What-Happen:autohome_hot",
  "What-Happen:autohome_video",
  "What-Happen:stock_sha",
  "What-Happen:stock_shb",
  "What-Happen:stock_sza",
  "What-Happen:stock_szb",
  "What-Happen:stock_cyb",
  "What-Happen:stock_hk",
  "What-Happen:stock_us",
]);

const knownExcluded = new Set([
  "DailyHotApi:52pojie",
  "DailyHotApi:hostloc",
]);

const coreProjects = new Set([
  "DailyHotApi",
  "NewsNow",
  "Next-Daily-Hot",
  "TrendRadar",
  "HotPush",
  "What-Happen",
  "HotList-Web",
]);

const capabilityAliases = new Map([
  ["HotList-Web:wbNews", "current:weibo-news"],
  ["Next-Daily-Hot:dongchedi", "semantic:dongchedi:dcdhot"],
]);

function tsInitializerMap(sourceFile) {
  const map = new Map();
  const visit = (node) => {
    if (ts.isVariableDeclaration(node) && ts.isIdentifier(node.name) && node.initializer) {
      map.set(node.name.text, node.initializer);
    }
    ts.forEachChild(node, visit);
  };
  visit(sourceFile);
  return map;
}

function evalTs(node, sourceFile, initializers, depth = 0) {
  if (!node || depth > 12) return undefined;
  if (
    ts.isAsExpression(node) ||
    ts.isSatisfiesExpression(node) ||
    ts.isParenthesizedExpression(node) ||
    ts.isTypeAssertionExpression(node)
  ) {
    return evalTs(node.expression, sourceFile, initializers, depth + 1);
  }
  if (ts.isStringLiteral(node) || ts.isNoSubstitutionTemplateLiteral(node)) return node.text;
  if (ts.isNumericLiteral(node)) return Number(node.text);
  if (node.kind === ts.SyntaxKind.TrueKeyword) return true;
  if (node.kind === ts.SyntaxKind.FalseKeyword) return false;
  if (node.kind === ts.SyntaxKind.NullKeyword) return null;
  if (ts.isIdentifier(node)) {
    if (node.text === "undefined") return undefined;
    return evalTs(initializers.get(node.text), sourceFile, initializers, depth + 1) ?? node.text;
  }
  if (ts.isArrayLiteralExpression(node)) {
    return node.elements.map((item) => evalTs(item, sourceFile, initializers, depth + 1));
  }
  if (ts.isObjectLiteralExpression(node)) {
    const result = {};
    for (const property of node.properties) {
      if (!ts.isPropertyAssignment(property) && !ts.isShorthandPropertyAssignment(property)) continue;
      const name = ts.isComputedPropertyName(property.name)
        ? property.name.getText(sourceFile)
        : property.name.text;
      result[name] = ts.isShorthandPropertyAssignment(property)
        ? evalTs(initializers.get(property.name.text), sourceFile, initializers, depth + 1)
        : evalTs(property.initializer, sourceFile, initializers, depth + 1);
    }
    return result;
  }
  if (ts.isTemplateExpression(node)) return node.getText(sourceFile);
  return node.getText(sourceFile);
}

function readTsConst(file, constName) {
  const text = readText(file);
  const sourceFile = ts.createSourceFile(file, text, ts.ScriptTarget.Latest, true);
  const initializers = tsInitializerMap(sourceFile);
  return evalTs(initializers.get(constName), sourceFile, initializers);
}

function collectDailyHotApi() {
  const dir = path.join(referenceRoot, "DailyHotApi-2.0.8/src/routes");
  for (const file of walk(dir, (item) => item.endsWith(".ts"))) {
    const key = path.basename(file, ".ts");
    addRecord({
      referenceProject: "DailyHotApi",
      referenceType: "fixed",
      referenceKey: key,
      platformKey: key,
      platformName: key,
      channelKey: key,
      channelName: key,
      sourceFile: file,
    });
  }
}

function collectNewsNow() {
  const file = path.join(referenceRoot, "newsnow-0.0.41/shared/sources.json");
  const data = readJson(file);
  for (const [key, value] of Object.entries(data)) {
    if (!value || typeof value !== "object" || value.redirect) continue;
    addRecord({
      referenceProject: "NewsNow",
      referenceType: "fixed",
      referenceKey: key,
      platformKey: key,
      platformName: value.name,
      channelKey: key,
      channelName: value.title || value.name,
      sourceUrl: value.home,
      enabled: !value.disable,
      sourceFile: file,
      notes: value.disable ? `disabled=${value.disable}` : "",
    });
  }
}

function collectNextDailyHot() {
  const dir = path.join(referenceRoot, "next-daily-hot-3.6.7/src/app/api");
  for (const file of walk(dir, (item) => item.endsWith("/route.ts"))) {
    const key = path.basename(path.dirname(file));
    addRecord({
      referenceProject: "Next-Daily-Hot",
      referenceType: "fixed",
      referenceKey: key,
      platformKey: key,
      platformName: key,
      channelKey: key,
      channelName: key,
      sourceFile: file,
    });
  }
}

function collectTrendRadar() {
  const file = path.join(referenceRoot, "TrendRadar-6.10.0/config/config.yaml");
  const data = YAML.parse(readText(file));
  for (const item of data?.platforms?.sources || []) {
    addRecord({
      referenceProject: "TrendRadar",
      referenceType: "fixed",
      referenceKey: item.id,
      platformKey: item.id,
      platformName: item.name,
      channelKey: item.id,
      channelName: item.name,
      sourceUrl: item.expected_domain || "",
      sourceFile: file,
    });
  }
  for (const item of data?.rss?.feeds || []) {
    addRecord({
      referenceProject: "TrendRadar",
      referenceType: "feed",
      referenceKey: item.id,
      platformKey: item.id,
      platformName: item.name,
      channelKey: item.id,
      channelName: item.name,
      sourceUrl: item.url,
      enabled: item.enabled !== false,
      sourceFile: file,
    });
  }
}

function collectHotPush() {
  const file = path.join(referenceRoot, "hotpush-main/backend/app/utils/sources.py");
  const text = readText(file);
  const block = text.match(/HOT_SOURCES\s*=\s*\{([\s\S]*?)\n\}/)?.[1] || "";
  for (const match of block.matchAll(/^\s{4}"([^"]+)":\s*\{/gm)) {
    addRecord({
      referenceProject: "HotPush",
      referenceType: "fixed",
      referenceKey: match[1],
      platformKey: match[1],
      platformName: match[1],
      channelKey: match[1],
      channelName: match[1],
      sourceFile: file,
    });
  }
}

function collectWhatHappen() {
  const file = path.join(referenceRoot, "what-happen-1.0.1/server/config/platforms.json");
  for (const group of readJson(file)) {
    for (const key of group.platform || []) {
      addRecord({
        referenceProject: "What-Happen",
        referenceType: "fixed",
        referenceKey: key,
        platformKey: key,
        platformName: key,
        channelKey: key,
        channelName: key,
        categories: [group.category],
        sourceFile: file,
      });
    }
  }
}

function collectHotListWeb() {
  const file = path.join(referenceRoot, "HotList-Web-main/src/App.vue");
  const text = readText(file);
  for (const match of text.matchAll(
    /\{\s*key:\s*'([^']+)',\s*name:\s*'([^']+)',\s*sub:\s*'([^']*)'/g,
  )) {
    addRecord({
      referenceProject: "HotList-Web",
      referenceType: "fixed",
      referenceKey: match[1],
      platformKey: match[2],
      platformName: match[2],
      channelKey: match[1],
      channelName: [match[2], match[3]].filter(Boolean).join(" - "),
      sourceFile: file,
    });
  }
}

function collectFolo() {
  const onboardingFile = path.join(
    referenceRoot,
    "Folo-desktop-v1.10.0/apps/mobile/src/modules/onboarding/feeds.json",
  );
  for (const item of readJson(onboardingFile)) {
    const routeMatch = String(item.url || "").match(/^rsshub:\/\/([^/]+)/);
    let host = "";
    try {
      host = new URL(item.url).hostname;
    } catch {
      host = routeMatch?.[1] || "";
    }
    addRecord({
      referenceProject: "Folo-Onboarding",
      referenceType: routeMatch ? "template-instance" : "feed",
      referenceKey: item.feedId,
      platformKey: routeMatch?.[1] || host || item.title,
      platformName: routeMatch?.[1] || host || item.title,
      channelKey: routeMatch ? item.url.replace(/^rsshub:\/\//, "") : item.feedId,
      channelName: item.title,
      route: routeMatch ? item.url : "",
      sourceUrl: item.url,
      language: item.language || "",
      sourceFile: onboardingFile,
    });
  }

  if (fs.existsSync(foloTrendingFile)) {
    const data = readJson(foloTrendingFile);
    for (const item of data.data || []) {
      const feed = item.feed || {};
      const routeMatch = String(feed.url || "").match(/^rsshub:\/\/([^/]+)/);
      let host = "";
      try {
        host = new URL(feed.siteUrl || feed.url).hostname;
      } catch {
        host = routeMatch?.[1] || "";
      }
      addRecord({
        referenceProject: "Folo-Trending",
        referenceType: routeMatch ? "template-instance" : "feed",
        referenceKey: item.feedId,
        platformKey: routeMatch?.[1] || host || feed.title,
        platformName: routeMatch?.[1] || host || feed.title,
        channelKey: routeMatch ? feed.url.replace(/^rsshub:\/\//, "") : item.feedId,
        channelName: feed.title,
        route: routeMatch ? feed.url : "",
        sourceUrl: feed.url,
        sourceFile: foloTrendingFile,
        notes: `subscriptions=${item.analytics?.subscriptionCount || 0}`,
      });
    }
  }

  const landingFile = path.join(
    referenceRoot,
    "Folo-desktop-v1.10.0/apps/landing/src/lib/landing-data.ts",
  );
  for (const [constName, type] of [
    ["HERO_FALLBACK", "feed-directory"],
    ["DISCOVER_FALLBACK", "platform-directory"],
  ]) {
    const list = readTsConst(landingFile, constName) || [];
    for (const item of list) {
      addRecord({
        referenceProject: `Folo-${constName}`,
        referenceType: type,
        referenceKey: item.key || item.host || item.title,
        platformKey: item.key || item.host || item.title,
        platformName: item.name || item.title,
        channelKey: item.key || item.host || item.title,
        channelName: item.name || item.title,
        sourceUrl: item.href || item.host || "",
        categories: item.categories || [],
        sourceFile: landingFile,
      });
    }
  }
}

function collectRssHub() {
  const routesDir = path.join(referenceRoot, "RSSHub/lib/routes");
  const files = walk(routesDir, (item) => /\.(ts|tsx)$/.test(item));
  const namespaceFiles = files.filter((item) => path.basename(item) === "namespace.ts");
  const namespaceRoots = namespaceFiles
    .map((item) => path.relative(routesDir, path.dirname(item)).split(path.sep).join("/"))
    .sort((a, b) => b.length - a.length);
  const namespaces = new Map();

  for (const file of namespaceFiles) {
    const root = path.relative(routesDir, path.dirname(file)).split(path.sep).join("/");
    const value = readTsConst(file, "namespace") || {};
    namespaces.set(root, {
      key: root,
      name: value.name || root,
      url: value.url || "",
      language: value.lang || "",
      categories: value.categories || [],
    });
  }

  const routeFiles = files.filter((item) => {
    if (path.basename(item) === "namespace.ts") return false;
    const text = readText(item);
    return /\bexport\s+const\s+route\b/.test(text);
  });

  for (const file of routeFiles) {
    const relative = path.relative(routesDir, file).split(path.sep).join("/");
    const root =
      namespaceRoots.find((candidate) => relative.startsWith(`${candidate}/`)) ||
      relative.split("/")[0];
    const namespace = namespaces.get(root) || {
      key: root,
      name: root,
      url: "",
      language: "",
      categories: [],
    };
    const route = readTsConst(file, "route") || {};
    let paths = Array.isArray(route.path) ? route.path : [route.path];
    paths = paths.filter(Boolean).map(String);
    if (!paths.length) paths = [`/${path.basename(file).replace(/\.(ts|tsx)$/, "")}`];
    const parameters = new Set(Object.keys(route.parameters || {}));
    for (const routePath of paths) {
      for (const match of routePath.matchAll(/:([A-Za-z0-9_]+)/g)) parameters.add(match[1]);
    }
    const parameterSchema =
      route.parameters && typeof route.parameters === "object" && !Array.isArray(route.parameters)
        ? { ...route.parameters }
        : {};
    for (const parameter of parameters) {
      if (!(parameter in parameterSchema)) {
        parameterSchema[parameter] = { name: parameter };
      }
    }
    addRecord({
      referenceProject: "RSSHub",
      referenceType: parameters.size ? "route-template" : "fixed-route",
      referenceKey: `${root}:${paths.join("|")}`,
      platformKey: root,
      platformName: namespace.name,
      channelKey: `${root}-${slug(route.name || paths[0])}`,
      channelName: route.name || paths[0],
      route: paths.map((item) => `/${root}${item}`).join(" | "),
      sourceUrl: route.url || namespace.url,
      parameters: [...parameters],
      parameterSchema,
      categories: route.categories || namespace.categories,
      language: namespace.language,
      nsfw: Boolean(route.features?.nsfw),
      sourceFile: file,
      notes: paths.length > 1 ? `aliases=${paths.join(",")}` : "",
    });
  }
}

function phpValue(node) {
  if (!node) return null;
  if (["string", "number", "boolean"].includes(node.kind)) return node.value;
  if (node.kind === "nullkeyword") return null;
  if (node.kind === "identifier") return node.name;
  if (node.kind === "array") {
    const hasKeys = node.items.some((item) => item?.key);
    if (!hasKeys) return node.items.map((item) => phpValue(item.value));
    const result = {};
    for (const item of node.items) {
      if (!item) continue;
      const key = item.key ? phpValue(item.key) : String(Object.keys(result).length);
      result[key] = phpValue(item.value);
    }
    return result;
  }
  return node.kind;
}

function collectRssBridge() {
  const dir = path.join(referenceRoot, "rss-bridge-2025-08-05/bridges");
  const parser = new PhpParser.Engine({
    parser: { extractDoc: true, suppressErrors: true },
    ast: { withPositions: true },
  });
  for (const file of walk(dir, (item) => item.endsWith("Bridge.php"))) {
    let ast;
    try {
      ast = parser.parseCode(readText(file));
    } catch (error) {
      addRecord({
        referenceProject: "RSS-Bridge",
        referenceType: "bridge-template",
        referenceKey: path.basename(file, ".php"),
        platformKey: path.basename(file, "Bridge.php"),
        platformName: path.basename(file, "Bridge.php"),
        channelKey: path.basename(file, ".php"),
        channelName: path.basename(file, ".php"),
        sourceFile: file,
        notes: `parse-error=${error.message}`,
      });
      continue;
    }
    const classNode = ast.children.find((item) => item.kind === "class");
    if (!classNode) continue;
    const constants = {};
    for (const statement of classNode.body || []) {
      if (statement.kind !== "classconstant") continue;
      for (const constant of statement.constants || []) {
        constants[constant.name.name] = phpValue(constant.value);
      }
    }
    const parameters = constants.PARAMETERS;
    const contexts =
      parameters && typeof parameters === "object" && !Array.isArray(parameters)
        ? Object.entries(parameters)
        : [["", Array.isArray(parameters) ? parameters[0] || {} : {}]];
    const effectiveContexts = contexts.length ? contexts : [["", {}]];
    for (const [contextName, contextParameters] of effectiveContexts) {
      addRecord({
        referenceProject: "RSS-Bridge",
        referenceType: "bridge-template",
        referenceKey: `${classNode.name.name}:${contextName || "default"}`,
        platformKey: classNode.name.name.replace(/Bridge$/, ""),
        platformName: constants.NAME || classNode.name.name.replace(/Bridge$/, ""),
        channelKey: `${classNode.name.name}-${contextName || "default"}`,
        channelName: contextName || constants.NAME || classNode.name.name,
        route: classNode.name.name,
        sourceUrl: constants.URI || "",
        parameters:
          contextParameters && typeof contextParameters === "object"
            ? Object.keys(contextParameters)
            : [],
        parameterSchema:
          contextParameters && typeof contextParameters === "object"
            ? contextParameters
            : {},
        nsfw: Boolean(constants.IS_NSFW),
        sourceFile: file,
        notes: constants.DESCRIPTION || "",
      });
    }
  }
}

collectDailyHotApi();
collectNewsNow();
collectNextDailyHot();
collectTrendRadar();
collectHotPush();
collectWhatHappen();
collectHotListWeb();
collectFolo();
collectRssHub();
collectRssBridge();

for (const record of records) {
  const coreId = `${record.referenceProject}:${record.referenceKey}`;
  const platformKey = normalizePlatformAlias(record.platformKey);
  const exactChannel = currentByChannelKey.get(record.channelKey);
  const platformMatches = currentByPlatform.get(platformKey) || [];
  const referenceSearch = compact(
    [record.platformKey, record.platformName, record.channelKey, record.channelName, record.route, record.sourceUrl].join(
      " ",
    ),
  );
  const semanticMatches = platformMatches.filter((item) => {
    const channelToken = compact(item.channelName);
    const keyToken = compact(item.channelKey.replace(platformKey, ""));
    return (
      (channelToken.length >= 2 && referenceSearch.includes(channelToken)) ||
      (keyToken.length >= 3 && referenceSearch.includes(keyToken))
    );
  });
  const allowUrlExactMatch =
    record.referenceProject.startsWith("Folo-") ||
    record.referenceType === "feed" ||
    record.referenceType === "feed-directory";
  const urlMatches = allowUrlExactMatch
    ? currentChannels.filter((item) => {
    if (!record.sourceUrl || record.sourceUrl.length < 8) return false;
    return item.configJson?.includes(record.sourceUrl) || item.homeUrl === record.sourceUrl;
      })
    : [];

  let status;
  let matches = [];
  if (knownExcluded.has(coreId) || record.nsfw) {
    status = "disabled_catalogued";
  } else if (knownCoreMissing.has(coreId)) {
    status = record.parameters.length ? "uncovered_template" : "uncovered_fixed";
  } else if (coreProjects.has(record.referenceProject)) {
    status = "covered_by_alias";
    matches = [
      ...new Set([
        ...platformMatches.map((item) => item.channelKey),
        ...semanticMatches.map((item) => item.channelKey),
      ]),
    ];
  } else if (exactChannel) {
    status = "covered_exact";
    matches = [exactChannel.channelKey];
  } else if (urlMatches.length) {
    status = "covered_exact";
    matches = urlMatches.map((item) => item.channelKey);
  } else if (semanticMatches.length) {
    status = "covered_by_alias";
    matches = semanticMatches.map((item) => item.channelKey);
  } else if (platformMatches.length) {
    status = "covered_platform_only";
    matches = platformMatches.map((item) => item.channelKey);
  } else if (record.parameters.length || record.referenceType.includes("template")) {
    status = "uncovered_template";
  } else {
    status = "uncovered_fixed";
  }

  record.normalizedPlatformKey = platformKey;
  record.coverageStatus = status;
  record.matchedCurrentChannels = [...new Set(matches)].sort();
  record.targetLifecycle =
    status === "covered_exact" || status === "covered_by_alias"
      ? record.matchedCurrentChannels
          .map((channelKey) => currentByChannelKey.get(channelKey)?.lifecycleStatus)
          .find(Boolean) || "active"
      : status === "disabled_catalogued"
        ? "disabled"
        : status === "uncovered_template"
          ? "disabled"
          : "candidate";

  const matchedClassifications = ["covered_exact", "covered_by_alias"].includes(status)
    ? record.matchedCurrentChannels
    .map((channelKey) => currentByChannelKey.get(channelKey))
        .filter(Boolean)
    : [];
  const matchedHotlist = matchedClassifications.find(
    (channel) => channel.targetSurface === "hotlist",
  );
  const matchedSubscription = matchedClassifications.find(
    (channel) => channel.targetSurface === "subscription",
  );
  const isRssReference =
    record.referenceProject.startsWith("Folo-") ||
    record.referenceProject === "RSSHub" ||
    record.referenceProject === "RSS-Bridge" ||
    record.referenceType === "feed" ||
    record.referenceType === "feed-directory" ||
    record.referenceType === "template-instance";
  const isCoreHotlistReference =
    (coreProjects.has(record.referenceProject) &&
      record.referenceProject !== "TrendRadar") ||
    (record.referenceProject === "TrendRadar" && record.referenceType === "fixed");
  const referenceHasRankingSignal = hasRankingSignal(
    record.channelName,
    record.route,
    record.notes,
  );
  const isPersonalizedReference = personalizedReferencePattern.test(
    [record.channelName, record.route, record.parameters.join(" ")].join(" "),
  );
  const isForcedSubscription = referenceSubscriptionOverrides.has(record.catalogId);

  record.rssAvailable = isRssReference;
  record.targetCollectMode =
    matchedHotlist?.collectMode ||
    matchedSubscription?.collectMode ||
    (isRssReference ? "rss" : "to_verify");

  if (status === "disabled_catalogued") {
    record.targetSurface = "disabled";
    record.contentSemantic = "disabled";
    record.boardSemantic = "feed";
    record.collectPolicy = "manual";
    record.subscribable = false;
    record.classificationConfidence = "high";
    record.importAction = "catalog_disabled";
    record.importReason = record.nsfw
      ? "NSFW 来源只登记禁用，不进入热榜或订阅目录"
      : "参考来源已停运、失效或明确不再启用，只登记禁用原因";
  } else if (matchedHotlist) {
    record.targetSurface = "hotlist";
    record.contentSemantic = "ranking";
    record.boardSemantic = matchedHotlist.targetBoardSemantic;
    record.collectPolicy = "always";
    record.subscribable = false;
    record.classificationConfidence = "high";
    record.importAction = "keep_existing_hotlist";
    record.importReason = `已由热榜渠道 ${matchedHotlist.channelKey} 覆盖`;
  } else if (matchedSubscription) {
    record.targetSurface = "subscription";
    record.contentSemantic = "feed";
    record.boardSemantic = "feed";
    record.collectPolicy = "on_subscribed";
    record.subscribable = true;
    record.classificationConfidence = "high";
    record.importAction = "use_existing_subscription";
    record.importReason = `已由订阅渠道 ${matchedSubscription.channelKey} 覆盖`;
  } else if (isForcedSubscription || isPersonalizedReference) {
    record.targetSurface = "subscription";
    record.contentSemantic = "feed";
    record.boardSemantic = "feed";
    record.collectPolicy = "on_subscribed";
    record.subscribable = true;
    record.classificationConfidence = "high";
    record.importAction =
      status === "uncovered_template"
        ? "add_subscription_template"
        : "add_subscription_channel";
    record.importReason = isForcedSubscription
      ? "参考实现实际输出最新或个人内容，不具备公共平台榜单语义"
      : "来源依赖用户、账号或作者参数，属于订阅实例而非公共热榜";
  } else if (isCoreHotlistReference) {
    record.targetSurface = "hotlist";
    record.contentSemantic = "ranking";
    record.boardSemantic = "rank";
    record.collectPolicy = "always";
    record.subscribable = false;
    record.classificationConfidence = "high";
    record.importAction =
      status === "uncovered_template" ? "add_hotlist_template" : "add_hotlist_channel";
    record.importReason = `${record.referenceProject} 将该来源作为平台热榜能力提供`;
  } else if (referenceHasRankingSignal) {
    record.targetSurface = "hotlist";
    record.contentSemantic = "ranking";
    record.boardSemantic = "rank";
    record.collectPolicy = "always";
    record.subscribable = false;
    record.classificationConfidence = "medium";
    record.importAction =
      status === "uncovered_template" ? "add_hotlist_template" : "add_hotlist_channel";
    record.importReason = "RSS 路由或 Bridge 上下文包含明确热门、排行或趋势语义";
  } else {
    record.targetSurface = "subscription";
    record.contentSemantic = "feed";
    record.boardSemantic = "feed";
    record.collectPolicy = "on_subscribed";
    record.subscribable = true;
    record.classificationConfidence = "high";
    record.importAction =
      status === "uncovered_template"
        ? "add_subscription_template"
        : "add_subscription_channel";
    record.importReason = "来源提供按发布时间更新的信息流，没有可靠排名证据";
  }

  const recordUsesTemplate =
    !["covered_exact", "covered_by_alias"].includes(record.coverageStatus) &&
    (record.coverageStatus === "uncovered_template" ||
      record.parameters.length ||
      record.referenceType.includes("template"));
  record.targetEntryType = recordUsesTemplate
    ? templateEntryType({
        referenceProjects: [record.referenceProject],
        route: record.route,
        parameters: record.parameters,
      })
    : "executable_channel";
  if (record.targetEntryType !== "executable_channel") {
    record.targetLifecycle = "disabled";
    record.collectPolicy = "manual";
    record.subscribable = false;
  }
  record.templateSchemaStatus =
    record.targetEntryType === "executable_channel"
      ? "not_required"
      : record.parameterSchemaJson !== "{}"
        ? "ready"
        : "missing";
}

const capabilityKey = (record) => {
  const explicitAlias = capabilityAliases.get(
    `${record.referenceProject}:${record.referenceKey}`,
  );
  if (explicitAlias) return explicitAlias;
  if (
    ["covered_exact", "covered_by_alias"].includes(record.coverageStatus) &&
    record.matchedCurrentChannels.length
  ) {
    return `current:${record.matchedCurrentChannels[0]}`;
  }
  if (record.referenceProject === "RSSHub") {
    return `rsshub:${String(record.route).split(" | ")[0]}`;
  }
  if (record.referenceProject === "RSS-Bridge") {
    return `rss-bridge:${record.referenceKey}`;
  }
  if (String(record.route).startsWith("rsshub://")) {
    return `rsshub:/${String(record.route).slice("rsshub://".length)}`;
  }
  if (record.sourceUrl) {
    try {
      const url = new URL(record.sourceUrl);
      return `url:${url.hostname.replace(/^www\./, "")}${url.pathname.replace(/\/+$/, "")}`;
    } catch {
      // Keep the fallback identity below.
    }
  }
  return `semantic:${record.normalizedPlatformKey}:${compact(record.channelName || record.channelKey)}`;
};

for (const record of records) {
  record.capabilityKey = capabilityKey(record);
}

records.sort((a, b) =>
  [a.referenceProject, a.platformKey, a.channelKey, a.referenceKey]
    .join("\u0000")
    .localeCompare([b.referenceProject, b.platformKey, b.channelKey, b.referenceKey].join("\u0000")),
);

const byProject = {};
const byStatus = {};
const capabilities = new Map();
for (const record of records) {
  byProject[record.referenceProject] ||= {
    total: 0,
    statuses: {},
    targetSurfaces: {},
    rssRecordCount: 0,
  };
  byProject[record.referenceProject].total += 1;
  byProject[record.referenceProject].statuses[record.coverageStatus] =
    (byProject[record.referenceProject].statuses[record.coverageStatus] || 0) + 1;
  byProject[record.referenceProject].targetSurfaces[record.targetSurface] =
    (byProject[record.referenceProject].targetSurfaces[record.targetSurface] || 0) + 1;
  if (record.rssAvailable) {
    byProject[record.referenceProject].rssRecordCount += 1;
  }
  byStatus[record.coverageStatus] = (byStatus[record.coverageStatus] || 0) + 1;
  if (!capabilities.has(record.capabilityKey)) capabilities.set(record.capabilityKey, []);
  capabilities.get(record.capabilityKey).push(record);
}

const uniqueReferencePlatforms = new Set(
  records.map((record) => `${record.referenceProject}:${record.normalizedPlatformKey}`),
);
const uniqueNormalizedPlatforms = new Set(records.map((record) => record.normalizedPlatformKey));
const coveredStatuses = new Set(["covered_exact", "covered_by_alias"]);
let coveredCapabilityCount = 0;
let missingCapabilityCount = 0;
let disabledCapabilityCount = 0;
const capabilityStatusCounts = {};
const normalizedCapabilities = [];
for (const capabilityRecords of capabilities.values()) {
  const coveredRecord = capabilityRecords.find((record) => coveredStatuses.has(record.coverageStatus));
  const allDisabled = capabilityRecords.every(
    (record) => record.coverageStatus === "disabled_catalogued",
  );
  const hasFixedMissing = capabilityRecords.some(
    (record) =>
      record.coverageStatus === "uncovered_fixed" ||
      (record.coverageStatus === "covered_platform_only" &&
        !record.parameters.length &&
        !record.referenceType.includes("template")),
  );
  const capabilityStatus = coveredRecord
    ? "covered"
    : allDisabled
      ? "disabled_catalogued"
      : hasFixedMissing
        ? "uncovered_fixed"
        : "uncovered_template";

  if (coveredRecord) {
    coveredCapabilityCount += 1;
  } else {
    missingCapabilityCount += 1;
  }
  if (allDisabled) {
    disabledCapabilityCount += 1;
  }
  capabilityStatusCounts[capabilityStatus] =
    (capabilityStatusCounts[capabilityStatus] || 0) + 1;

  const representative =
    coveredRecord ||
    capabilityRecords.find(
      (record) => !record.parameters.length && !record.referenceType.includes("template"),
    ) ||
    capabilityRecords[0];
  const activeSurfaces = new Set(
    capabilityRecords
      .map((record) => record.targetSurface)
      .filter((surface) => surface && surface !== "disabled"),
  );
  const targetSurface = allDisabled
    ? "disabled"
    : coveredRecord?.targetSurface ||
      (activeSurfaces.has("hotlist") ? "hotlist" : "subscription");
  const contentSemantic =
    targetSurface === "hotlist"
      ? "ranking"
      : targetSurface === "subscription"
        ? "feed"
        : "disabled";
  const rssAvailable = capabilityRecords.some((record) => record.rssAvailable);
  const platformCatalogStatus = currentPlatformKeys.has(representative.normalizedPlatformKey)
    ? "existing"
    : "missing";
  const channelCatalogStatus = capabilityStatus === "covered" ? "existing" : "missing";
  const matchedCurrentChannel =
    capabilityStatus === "covered"
      ? capabilityRecords
          .flatMap((record) => record.matchedCurrentChannels || [])
          .map((channelKey) => currentByChannelKey.get(channelKey))
          .find(Boolean)
      : undefined;
  const targetCollectMode =
    matchedCurrentChannel?.collectMode ||
    (capabilityRecords.every((record) => record.rssAvailable)
      ? "rss"
      : representative.targetCollectMode);
  const importAction =
    capabilityStatus === "covered"
      ? targetSurface === "hotlist"
        ? "keep_existing_hotlist"
        : "use_existing_subscription"
      : capabilityStatus === "disabled_catalogued"
        ? "catalog_disabled"
        : targetSurface === "hotlist"
          ? capabilityStatus === "uncovered_template"
            ? "add_hotlist_template"
            : "add_hotlist_channel"
          : capabilityStatus === "uncovered_template"
            ? "add_subscription_template"
            : "add_subscription_channel";
  const targetEntryType =
    capabilityStatus === "uncovered_template" ||
    (capabilityStatus === "disabled_catalogued" &&
      (representative.parameters.length ||
        representative.referenceType.includes("template")))
      ? templateEntryType({
          referenceProjects: capabilityRecords.map((record) => record.referenceProject),
          routes: capabilityRecords.map((record) => record.route).filter(Boolean),
          parameters: capabilityRecords.flatMap((record) => record.parameters || []),
        })
      : "executable_channel";
  const parameterSchemaJson = JSON.stringify(
    Object.fromEntries(
      capabilityRecords
        .filter((record) => record.parameterSchemaJson !== "{}")
        .map((record) => [record.catalogId, JSON.parse(record.parameterSchemaJson)]),
    ),
  );
  const templateSchemaStatus =
    targetEntryType === "executable_channel"
      ? "not_required"
      : parameterSchemaJson !== "{}"
        ? "ready"
        : "missing";
  const importReason =
    capabilityRecords.find((record) => record.targetSurface === targetSurface)?.importReason ||
    representative.importReason;
  const supportingRecords = capabilityRecords.filter(
    (record) => record.targetSurface === targetSurface,
  );
  const rssCatalogStatus = !rssAvailable
    ? "not_rss"
    : channelCatalogStatus === "existing"
      ? "organized_channel"
      : platformCatalogStatus === "existing"
        ? "platform_only"
        : "missing_platform";
  normalizedCapabilities.push({
    capabilityKey: representative.capabilityKey,
    platformKey: representative.normalizedPlatformKey,
    platformName: representative.platformName,
    channelKey: representative.channelKey,
    channelName: representative.channelName,
    capabilityStatus,
    targetLifecycle:
      capabilityStatus === "covered"
        ? matchedCurrentChannel?.lifecycleStatus || "active"
        : capabilityStatus === "disabled_catalogued"
          ? "disabled"
          : capabilityStatus === "uncovered_template"
            ? "disabled"
            : "candidate",
    targetEntryType,
    templateSchemaStatus,
    targetSurface,
    contentSemantic,
    boardSemantic:
      targetSurface === "hotlist"
        ? coveredRecord?.boardSemantic || "rank"
        : targetSurface === "subscription"
          ? "feed"
          : representative.boardSemantic || "feed",
    targetCollectMode,
    referenceCollectModes: [
      ...new Set(capabilityRecords.map((record) => record.targetCollectMode).filter(Boolean)),
    ].sort(),
    collectPolicy:
      capabilityStatus === "uncovered_template"
        ? "manual"
        : targetSurface === "hotlist"
        ? "always"
        : targetSurface === "subscription"
          ? "on_subscribed"
          : "manual",
    subscribable:
      capabilityStatus !== "uncovered_template" && targetSurface === "subscription",
    rssAvailable,
    platformCatalogStatus,
    channelCatalogStatus,
    rssCatalogStatus,
    classificationConfidence:
      coveredRecord ||
      (activeSurfaces.size <= 1 &&
        supportingRecords.some((record) => record.classificationConfidence === "high"))
        ? "high"
        : "medium",
    importAction,
    importReason,
    parameters: [
      ...new Set(capabilityRecords.flatMap((record) => record.parameters || [])),
    ].sort(),
    parameterSchemaJson,
    routes: [
      ...new Set(capabilityRecords.map((record) => record.route).filter(Boolean)),
    ].sort(),
    sourceUrls: [
      ...new Set(capabilityRecords.map((record) => record.sourceUrl).filter(Boolean)),
    ].sort(),
    referenceProjects: [
      ...new Set(capabilityRecords.map((record) => record.referenceProject)),
    ].sort(),
    referenceCatalogIds: capabilityRecords.map((record) => record.catalogId).sort(),
    matchedCurrentChannels: [
      ...new Set(capabilityRecords.flatMap((record) => record.matchedCurrentChannels || [])),
    ].sort(),
    nsfw: capabilityRecords.some((record) => record.nsfw),
    institutionTypes: [
      ...new Set(capabilityRecords.flatMap((record) => record.institutionTypes || [])),
    ].sort(),
    sourceFiles: [
      ...new Set(capabilityRecords.map((record) => record.sourceFile).filter(Boolean)),
    ].sort(),
  });
}
normalizedCapabilities.sort((a, b) =>
  [a.platformKey, a.channelKey, a.capabilityKey]
    .join("\u0000")
    .localeCompare([b.platformKey, b.channelKey, b.capabilityKey].join("\u0000")),
);
const uniqueCapabilityPlatforms = new Set(
  normalizedCapabilities.map((capability) => capability.platformKey),
);
const platformCoverageMap = new Map();
for (const capability of normalizedCapabilities) {
  if (!platformCoverageMap.has(capability.platformKey)) {
    platformCoverageMap.set(capability.platformKey, {
      platformKey: capability.platformKey,
      platformName: capability.platformName,
      platformCatalogStatus: capability.platformCatalogStatus,
      capabilityCount: 0,
      coveredCapabilityCount: 0,
      missingHotlistCount: 0,
      missingSubscriptionCount: 0,
      disabledCapabilityCount: 0,
      fixedMissingCount: 0,
      templateMissingCount: 0,
      rssCapabilityCount: 0,
      missingRssCapabilityCount: 0,
      targetSurfaces: new Set(),
      referenceProjects: new Set(),
    });
  }
  const platform = platformCoverageMap.get(capability.platformKey);
  platform.capabilityCount += 1;
  platform.targetSurfaces.add(capability.targetSurface);
  for (const project of capability.referenceProjects) {
    platform.referenceProjects.add(project);
  }
  if (capability.capabilityStatus === "covered") {
    platform.coveredCapabilityCount += 1;
  } else if (capability.capabilityStatus === "disabled_catalogued") {
    platform.disabledCapabilityCount += 1;
  } else {
    if (capability.targetSurface === "hotlist") {
      platform.missingHotlistCount += 1;
    }
    if (capability.targetSurface === "subscription") {
      platform.missingSubscriptionCount += 1;
    }
    if (capability.capabilityStatus === "uncovered_fixed") {
      platform.fixedMissingCount += 1;
    }
    if (capability.capabilityStatus === "uncovered_template") {
      platform.templateMissingCount += 1;
    }
  }
  if (capability.rssAvailable) {
    platform.rssCapabilityCount += 1;
    if (!["covered", "disabled_catalogued"].includes(capability.capabilityStatus)) {
      platform.missingRssCapabilityCount += 1;
    }
  }
}
const platformCoverage = [...platformCoverageMap.values()]
  .map((platform) => ({
    ...platform,
    targetSurfaces: [...platform.targetSurfaces].sort(),
    referenceProjects: [...platform.referenceProjects].sort(),
    importAction:
      platform.platformCatalogStatus === "existing" ? "keep_existing_platform" : "add_platform",
  }))
  .sort((a, b) => a.platformKey.localeCompare(b.platformKey));
const missingPlatforms = platformCoverage.filter(
  (platform) => platform.platformCatalogStatus === "missing",
);
const missingHotlists = normalizedCapabilities.filter(
  (capability) =>
    capability.targetSurface === "hotlist" &&
    ["uncovered_fixed", "uncovered_template"].includes(capability.capabilityStatus),
);
const missingSubscriptions = normalizedCapabilities.filter(
  (capability) =>
    capability.targetSurface === "subscription" &&
    ["uncovered_fixed", "uncovered_template"].includes(capability.capabilityStatus),
);

const referenceProjectNames = [
  "DailyHot",
  "DailyHotApi",
  "Folo",
  "HotList-Web",
  "RSSHub",
  "TrendRadar",
  "HotPush",
  "NewsNow",
  "Next Daily Hot",
  "RSS-Bridge",
  "What-Happen",
];
const referenceProjectAliases = {
  "Next-Daily-Hot": "Next Daily Hot",
};
const referenceProjectSummaryMap = new Map(
  referenceProjectNames.map((project) => [
    project,
    {
      referenceProject: project,
      retainedRecordCount: 0,
      hotlistRecordCount: 0,
      subscriptionRecordCount: 0,
      disabledRecordCount: 0,
      rssRecordCount: 0,
      coveredRecordCount: 0,
      platformOnlyRecordCount: 0,
      uncoveredFixedRecordCount: 0,
      uncoveredTemplateRecordCount: 0,
    },
  ]),
);
for (const record of records) {
  const project = record.referenceProject.startsWith("Folo-")
    ? "Folo"
    : referenceProjectAliases[record.referenceProject] || record.referenceProject;
  const projectSummary = referenceProjectSummaryMap.get(project);
  if (!projectSummary) continue;
  projectSummary.retainedRecordCount += 1;
  projectSummary[`${record.targetSurface}RecordCount`] += 1;
  if (coveredStatuses.has(record.coverageStatus)) {
    projectSummary.coveredRecordCount += 1;
  } else if (record.coverageStatus === "uncovered_fixed") {
    projectSummary.uncoveredFixedRecordCount += 1;
  } else if (record.coverageStatus === "uncovered_template") {
    projectSummary.uncoveredTemplateRecordCount += 1;
  } else if (record.coverageStatus === "covered_platform_only") {
    projectSummary.platformOnlyRecordCount += 1;
  }
  if (record.rssAvailable) {
    projectSummary.rssRecordCount += 1;
  }
}
const referenceProjectSummary = [
  ...referenceProjectSummaryMap.values(),
];
for (const record of records) {
  record.platformCatalogStatus = currentPlatformKeys.has(record.normalizedPlatformKey)
    ? "existing"
    : "missing";
  record.channelCatalogStatus = coveredStatuses.has(record.coverageStatus)
    ? "existing"
    : "missing";
  record.rssCatalogStatus = !record.rssAvailable
    ? "not_rss"
    : coveredStatuses.has(record.coverageStatus)
      ? "organized_channel"
      : record.platformCatalogStatus === "existing"
        ? "platform_only"
        : "missing_platform";
}

const referenceCurrentPlatformOverlap = [...uniqueCapabilityPlatforms].filter((key) =>
  currentPlatformKeys.has(key),
).length;

const currentClassificationCounts = currentChannels.reduce((result, channel) => {
  result.byCollectMode[channel.collectMode] =
    (result.byCollectMode[channel.collectMode] || 0) + 1;
  result.byTargetSurface[channel.targetSurface] =
    (result.byTargetSurface[channel.targetSurface] || 0) + 1;
  const crossKey = `${channel.targetSurface}:${channel.collectMode}`;
  result.bySurfaceAndMode[crossKey] = (result.bySurfaceAndMode[crossKey] || 0) + 1;
  result.byClassificationConfidence[channel.classificationConfidence] =
    (result.byClassificationConfidence[channel.classificationConfidence] || 0) + 1;
  return result;
}, {
  byCollectMode: {},
  byTargetSurface: {},
  bySurfaceAndMode: {},
  byClassificationConfidence: {},
});
currentClassificationCounts.byTargetSurfacePlatformCount = Object.fromEntries(
  ["hotlist", "subscription", "disabled"].map((surface) => [
    surface,
    new Set(
      currentChannels
        .filter((channel) => channel.targetSurface === surface)
        .map((channel) => channel.platformKey),
    ).size,
  ]),
);
currentClassificationCounts.boardSemanticChangeCount = currentChannels.filter(
  (channel) => channel.targetBoardSemantic !== channel.boardSemantic,
).length;

const capabilityClassificationCounts = normalizedCapabilities.reduce(
  (result, capability) => {
    result.byTargetSurface[capability.targetSurface] =
      (result.byTargetSurface[capability.targetSurface] || 0) + 1;
    result.byImportAction[capability.importAction] =
      (result.byImportAction[capability.importAction] || 0) + 1;
    result.byClassificationConfidence[capability.classificationConfidence] =
      (result.byClassificationConfidence[capability.classificationConfidence] || 0) + 1;
    result.byTargetEntryType[capability.targetEntryType] =
      (result.byTargetEntryType[capability.targetEntryType] || 0) + 1;
    result.byTemplateSchemaStatus[capability.templateSchemaStatus] =
      (result.byTemplateSchemaStatus[capability.templateSchemaStatus] || 0) + 1;
    if (capability.rssAvailable) {
      result.rssCapabilityCount += 1;
      if (capability.capabilityStatus === "covered") {
        result.organizedRssCapabilityCount += 1;
      } else if (capability.capabilityStatus === "disabled_catalogued") {
        result.disabledRssCapabilityCount += 1;
      } else {
        result.missingRssCapabilityCount += 1;
      }
      if (
        capability.platformCatalogStatus === "missing" &&
        capability.capabilityStatus !== "disabled_catalogued"
      ) {
        result.rssMissingPlatformCapabilityCount += 1;
      }
    }
    return result;
  },
  {
    byTargetSurface: {},
    byImportAction: {},
    byClassificationConfidence: {},
    byTargetEntryType: {},
    byTemplateSchemaStatus: {},
    rssCapabilityCount: 0,
    organizedRssCapabilityCount: 0,
    missingRssCapabilityCount: 0,
    disabledRssCapabilityCount: 0,
    rssMissingPlatformCapabilityCount: 0,
  },
);
capabilityClassificationCounts.byTargetSurfacePlatformCount = Object.fromEntries(
  ["hotlist", "subscription", "disabled"].map((surface) => [
    surface,
    new Set(
      normalizedCapabilities
        .filter((capability) => capability.targetSurface === surface)
        .map((capability) => capability.platformKey),
    ).size,
  ]),
);
capabilityClassificationCounts.missingPlatformCountBySurface = Object.fromEntries(
  ["hotlist", "subscription"].map((surface) => [
    surface,
    new Set(
      normalizedCapabilities
        .filter(
          (capability) =>
            capability.targetSurface === surface &&
            capability.platformCatalogStatus === "missing" &&
            !["covered", "disabled_catalogued"].includes(capability.capabilityStatus),
        )
        .map((capability) => capability.platformKey),
    ).size,
  ]),
);
capabilityClassificationCounts.rssMissingPlatformCount = new Set(
  normalizedCapabilities
    .filter(
      (capability) =>
        capability.rssAvailable &&
        capability.platformCatalogStatus === "missing" &&
        !["covered", "disabled_catalogued"].includes(capability.capabilityStatus),
    )
    .map((capability) => capability.platformKey),
).size;

const summary = {
  generatedAt: new Date().toISOString(),
  referenceRoot,
  currentChannelCount: currentChannels.length,
  currentClassificationCounts,
  universityRecordCount: institutionalRecords.filter((record) =>
    record.institutionTypes.includes("university"),
  ).length,
  universityPlatformCount: new Set(
    institutionalRecords
      .filter((record) => record.institutionTypes.includes("university"))
      .map((record) => record.platformKey),
  ).size,
  governmentRecordCount: institutionalRecords.filter((record) =>
    record.institutionTypes.includes("government"),
  ).length,
  governmentPlatformCount: new Set(
    institutionalRecords
      .filter((record) => record.institutionTypes.includes("government"))
      .map((record) => record.platformKey),
  ).size,
  excludedRecordCount: 0,
  rawReferenceRecordCount: records.length,
  uniqueCapabilityCount: capabilities.size,
  coveredCapabilityCount,
  missingCapabilityCount,
  disabledCapabilityCount,
  capabilityStatusCounts,
  uniqueReferenceProjectPlatformCount: uniqueReferencePlatforms.size,
  uniqueNormalizedPlatformCount: uniqueNormalizedPlatforms.size,
  uniqueCapabilityPlatformCount: uniqueCapabilityPlatforms.size,
  currentPlatformCount: currentPlatformKeys.size,
  referenceCurrentPlatformOverlap,
  missingReferencePlatformCount:
    uniqueCapabilityPlatforms.size - referenceCurrentPlatformOverlap,
  platformUnionCount:
    new Set([...uniqueCapabilityPlatforms, ...currentPlatformKeys]).size,
  capabilityClassificationCounts,
  byStatus,
  byProject,
};

const templatePolicyIssues = normalizedCapabilities.filter(
  (capability) =>
    capability.capabilityStatus === "uncovered_template" &&
    (capability.targetLifecycle !== "disabled" ||
      capability.collectPolicy !== "manual" ||
      capability.subscribable !== false),
);
const recordTemplatePolicyIssues = records.filter(
  (record) =>
    record.targetEntryType !== "executable_channel" &&
    (record.targetLifecycle !== "disabled" ||
      record.collectPolicy !== "manual" ||
      record.subscribable !== false),
);
const personalizedHotlistIssues = normalizedCapabilities.filter(
  (capability) =>
    capability.capabilityStatus !== "covered" &&
    capability.targetSurface === "hotlist" &&
    personalizedReferencePattern.test(
      [
        capability.channelName,
        ...(capability.routes || []),
        ...(capability.parameters || []),
      ].join(" "),
    ),
);
const missingClassificationIssues = normalizedCapabilities.filter((capability) =>
  [
    "targetSurface",
    "contentSemantic",
    "boardSemantic",
    "targetCollectMode",
    "targetEntryType",
    "templateSchemaStatus",
    "collectPolicy",
    "targetLifecycle",
    "platformCatalogStatus",
    "channelCatalogStatus",
    "rssCatalogStatus",
    "classificationConfidence",
    "importAction",
    "importReason",
  ].some((field) => capability[field] === undefined || capability[field] === ""),
);

if (
  templatePolicyIssues.length ||
  recordTemplatePolicyIssues.length ||
  personalizedHotlistIssues.length ||
  missingClassificationIssues.length
) {
  throw new Error(
    [
      "Hotspot reference audit classification validation failed.",
      `templatePolicyIssues=${templatePolicyIssues.length}`,
      `recordTemplatePolicyIssues=${recordTemplatePolicyIssues.length}`,
      `personalizedHotlistIssues=${personalizedHotlistIssues.length}`,
      `missingClassificationIssues=${missingClassificationIssues.length}`,
      personalizedHotlistIssues.length
        ? `personalizedHotlistKeys=${personalizedHotlistIssues
            .slice(0, 10)
            .map((capability) => capability.capabilityKey)
            .join(",")}`
        : "",
    ]
      .filter(Boolean)
      .join(" "),
  );
}

fs.mkdirSync(outputDir, { recursive: true });
fs.writeFileSync(path.join(outputDir, "catalog.json"), `${JSON.stringify(records, null, 2)}\n`);
fs.writeFileSync(path.join(outputDir, "summary.json"), `${JSON.stringify(summary, null, 2)}\n`);
fs.writeFileSync(
  path.join(outputDir, "capabilities.json"),
  `${JSON.stringify(normalizedCapabilities, null, 2)}\n`,
);
fs.writeFileSync(
  path.join(outputDir, "current-channels.json"),
  `${JSON.stringify(currentChannels, null, 2)}\n`,
);
fs.writeFileSync(
  path.join(outputDir, "current-platform-coverage.json"),
  `${JSON.stringify(currentPlatformCoverage, null, 2)}\n`,
);
fs.writeFileSync(
  path.join(outputDir, "platform-coverage.json"),
  `${JSON.stringify(platformCoverage, null, 2)}\n`,
);
fs.writeFileSync(
  path.join(outputDir, "missing-platforms.json"),
  `${JSON.stringify(missingPlatforms, null, 2)}\n`,
);
fs.writeFileSync(
  path.join(outputDir, "missing-hotlists.json"),
  `${JSON.stringify(missingHotlists, null, 2)}\n`,
);
fs.writeFileSync(
  path.join(outputDir, "missing-subscriptions.json"),
  `${JSON.stringify(missingSubscriptions, null, 2)}\n`,
);
fs.writeFileSync(
  path.join(outputDir, "reference-project-summary.json"),
  `${JSON.stringify(referenceProjectSummary, null, 2)}\n`,
);
const sortedInstitutionalRecords = [...institutionalRecords].sort((a, b) =>
  [a.institutionTypes.join("|"), a.platformKey, a.referenceProject, a.referenceKey]
    .join("\u0000")
    .localeCompare(
      [b.institutionTypes.join("|"), b.platformKey, b.referenceProject, b.referenceKey].join("\u0000"),
    ),
);
fs.writeFileSync(
  path.join(outputDir, "institutional-sources.json"),
  `${JSON.stringify(sortedInstitutionalRecords, null, 2)}\n`,
);
fs.rmSync(path.join(outputDir, "excluded.json"), { force: true });
fs.rmSync(path.join(outputDir, "excluded.csv"), { force: true });

const csvColumns = [
  "catalogId",
  "referenceProject",
  "referenceType",
  "referenceKey",
  "platformKey",
  "platformName",
  "channelKey",
  "channelName",
  "route",
  "sourceUrl",
  "parameters",
  "parameterSchemaJson",
  "language",
  "nsfw",
  "coverageStatus",
  "matchedCurrentChannels",
  "targetLifecycle",
  "targetEntryType",
  "templateSchemaStatus",
  "targetSurface",
  "contentSemantic",
  "boardSemantic",
  "targetCollectMode",
  "collectPolicy",
  "subscribable",
  "rssAvailable",
  "platformCatalogStatus",
  "channelCatalogStatus",
  "rssCatalogStatus",
  "classificationConfidence",
  "importAction",
  "importReason",
  "sourceFile",
  "notes",
  "institutionTypes",
];
const csv = [csvColumns.join(",")];
for (const record of records) {
  csv.push(
    csvColumns
      .map((column) => {
        const value = Array.isArray(record[column]) ? record[column].join("|") : record[column] ?? "";
        return `"${String(value).replaceAll('"', '""')}"`;
      })
      .join(","),
  );
}
fs.writeFileSync(path.join(outputDir, "catalog.csv"), `${csv.join("\n")}\n`);

const capabilityCsvColumns = [
  "capabilityKey",
  "platformKey",
  "platformName",
  "channelKey",
  "channelName",
  "capabilityStatus",
  "targetLifecycle",
  "targetEntryType",
  "templateSchemaStatus",
  "targetSurface",
  "contentSemantic",
  "boardSemantic",
  "targetCollectMode",
  "referenceCollectModes",
  "collectPolicy",
  "subscribable",
  "rssAvailable",
  "platformCatalogStatus",
  "channelCatalogStatus",
  "rssCatalogStatus",
  "classificationConfidence",
  "importAction",
  "importReason",
  "parameters",
  "parameterSchemaJson",
  "routes",
  "sourceUrls",
  "referenceProjects",
  "matchedCurrentChannels",
  "nsfw",
  "institutionTypes",
  "sourceFiles",
];
const capabilityCsv = [capabilityCsvColumns.join(",")];
for (const capability of normalizedCapabilities) {
  capabilityCsv.push(
    capabilityCsvColumns
      .map((column) => {
        const value = Array.isArray(capability[column])
          ? capability[column].join("|")
          : capability[column] ?? "";
        return `"${String(value).replaceAll('"', '""')}"`;
      })
      .join(","),
  );
}
fs.writeFileSync(path.join(outputDir, "capabilities.csv"), `${capabilityCsv.join("\n")}\n`);

const currentChannelCsvColumns = [
  "platformKey",
  "channelKey",
  "channelName",
  "collectMode",
  "boardSemantic",
  "targetSurface",
  "contentSemantic",
  "targetBoardSemantic",
  "collectPolicy",
  "subscribable",
  "lifecycleStatus",
  "complianceStatus",
  "frontendVisible",
  "targetHotlistVisible",
  "importAction",
  "classificationConfidence",
  "importReason",
  "homeUrl",
];
const currentChannelCsv = [currentChannelCsvColumns.join(",")];
for (const channel of currentChannels) {
  currentChannelCsv.push(
    currentChannelCsvColumns
      .map((column) => `"${String(channel[column] ?? "").replaceAll('"', '""')}"`)
      .join(","),
  );
}
fs.writeFileSync(
  path.join(outputDir, "current-channels.csv"),
  `${currentChannelCsv.join("\n")}\n`,
);

const writeCsv = (filename, columns, rows) => {
  const output = [columns.map((column) => column.header).join(",")];
  for (const row of rows) {
    output.push(
      columns
        .map((column) => {
          const rawValue = row[column.key];
          const value = Array.isArray(rawValue) ? rawValue.join("|") : rawValue ?? "";
          return `"${String(value).replaceAll('"', '""')}"`;
        })
        .join(","),
    );
  }
  fs.writeFileSync(path.join(outputDir, filename), `${output.join("\n")}\n`);
};

const focusedCapabilityColumns = capabilityCsvColumns.map((key) => ({
  key,
  header: key,
}));
writeCsv("missing-hotlists.csv", focusedCapabilityColumns, missingHotlists);
writeCsv("missing-subscriptions.csv", focusedCapabilityColumns, missingSubscriptions);

const currentPlatformCoverageColumns = [
  "platformKey",
  "platformName",
  "platformType",
  "lifecycleStatus",
  "platformRole",
  "targetSurfaces",
  "channelCount",
  "hotlistChannelCount",
  "subscriptionChannelCount",
  "disabledChannelCount",
  "rssChannelCount",
  "jsonChannelCount",
  "htmlChannelCount",
  "adapterChannelCount",
  "channelKeys",
].map((key) => ({ key, header: key }));
writeCsv(
  "current-platform-coverage.csv",
  currentPlatformCoverageColumns,
  currentPlatformCoverage,
);

const platformCoverageColumns = [
  "platformKey",
  "platformName",
  "platformCatalogStatus",
  "targetSurfaces",
  "capabilityCount",
  "coveredCapabilityCount",
  "missingHotlistCount",
  "missingSubscriptionCount",
  "fixedMissingCount",
  "templateMissingCount",
  "rssCapabilityCount",
  "missingRssCapabilityCount",
  "disabledCapabilityCount",
  "referenceProjects",
  "importAction",
].map((key) => ({ key, header: key }));
writeCsv("platform-coverage.csv", platformCoverageColumns, platformCoverage);
writeCsv("missing-platforms.csv", platformCoverageColumns, missingPlatforms);

const referenceProjectSummaryColumns = [
  "referenceProject",
  "retainedRecordCount",
  "hotlistRecordCount",
  "subscriptionRecordCount",
  "disabledRecordCount",
  "rssRecordCount",
  "coveredRecordCount",
  "platformOnlyRecordCount",
  "uncoveredFixedRecordCount",
  "uncoveredTemplateRecordCount",
].map((key) => ({ key, header: key }));
writeCsv(
  "reference-project-summary.csv",
  referenceProjectSummaryColumns,
  referenceProjectSummary,
);

const institutionalCsvColumns = [
  "institutionTypes",
  "referenceProject",
  "referenceKey",
  "platformKey",
  "platformName",
  "channelName",
  "route",
  "sourceUrl",
  "categories",
  "sourceFile",
];
const institutionalCsv = [institutionalCsvColumns.join(",")];
for (const record of sortedInstitutionalRecords) {
  institutionalCsv.push(
    institutionalCsvColumns
      .map((column) => {
        const value = Array.isArray(record[column]) ? record[column].join("|") : record[column] ?? "";
        return `"${String(value).replaceAll('"', '""')}"`;
      })
      .join(","),
  );
}
fs.writeFileSync(
  path.join(outputDir, "institutional-sources.csv"),
  `${institutionalCsv.join("\n")}\n`,
);

console.log(JSON.stringify(summary, null, 2));
