#!/usr/bin/env node

import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import {
  isSensitiveParameter,
  semanticParameterTitle,
} from "./hotspot-parameter-semantics.mjs";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const catalogPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json",
);
const snapshotPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/rss-bridge-parameters.snapshot.json",
);
const runtimeSnapshotPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/rss-bridge-runtime-catalog.snapshot.json",
);
const validationSnapshotPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/rss-bridge-live-validation.snapshot.json",
);
const channelOverridesPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/rss-bridge-channel-overrides.json",
);
const availabilityPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/verification/channel-availability-overrides.json",
);
const checkOnly = process.argv.includes("--check");

const PLATFORM_ID_BASE = 1_113_000_000_000_000n;
const CHANNEL_ID_BASE = 1_114_000_000_000_000n;
const ID_RANGE = 900_000_000_000n;
const MAX_CHANNEL_KEY_LENGTH = 128;
const TEMPLATE_VERSION = "rss-bridge-2025-08-05";
const INTERNAL_TEST_BRIDGES = new Set([
  "demobridge",
  "feedexpanderexamplebridge",
  "feedexpandertestbridge",
]);
const SERVER_CONFIGURATION_BRIDGES = new Map([
  ["twitterv2bridge", ["twitterv2apitoken"]],
  ["vk2bridge", ["access_token"]],
]);
const RUNTIME_BRIDGE_ALIASES = new Map([
  ["githubpullrequestbridge", "GithubPullRequestBridge"],
  ["soundcloudbridge", "SoundcloudBridge"],
  ["usestechbridge", "UsesTechBridge"],
]);

const PARAMETER_TITLES = new Map([
  ["account", "账号"],
  ["accountid", "账号 ID"],
  ["album", "专辑"],
  ["app", "应用"],
  ["appid", "应用 ID"],
  ["artist", "艺人 ID"],
  ["asin", "商品 ASIN"],
  ["author", "作者"],
  ["band", "乐队"],
  ["board", "板块"],
  ["branch", "分支"],
  ["category", "分类"],
  ["cat", "分类"],
  ["channel", "频道"],
  ["city", "城市"],
  ["clientid", "客户端 ID"],
  ["clientsecret", "客户端密钥"],
  ["comments", "包含评论"],
  ["community", "社区"],
  ["content", "内容类型"],
  ["cookie", "站点 Cookie"],
  ["count", "返回数量"],
  ["country", "国家或地区"],
  ["date", "日期"],
  ["days", "最近天数"],
  ["department", "部门"],
  ["departement", "地区"],
  ["description", "包含描述"],
  ["distance", "距离范围"],
  ["domain", "域名"],
  ["edition", "版本"],
  ["email", "邮箱"],
  ["ext", "文件扩展名"],
  ["feed", "订阅源"],
  ["filter", "筛选条件"],
  ["frontend", "访问前端"],
  ["full", "获取全文"],
  ["fullarticle", "获取全文"],
  ["fullcontent", "获取全文"],
  ["group", "分组"],
  ["groupid", "分组 ID"],
  ["hashtag", "话题标签"],
  ["host", "服务地址"],
  ["id", "内容 ID"],
  ["image", "包含图片"],
  ["instance", "实例地址"],
  ["issue", "议题编号"],
  ["keyword", "关键词"],
  ["label", "标签"],
  ["lang", "语言"],
  ["language", "语言"],
  ["limit", "返回数量"],
  ["listid", "列表 ID"],
  ["locale", "语言和地区"],
  ["location", "地区"],
  ["maxprice", "最高价格"],
  ["media", "媒体类型"],
  ["minprice", "最低价格"],
  ["mode", "模式"],
  ["name", "名称"],
  ["order", "排序方式"],
  ["owner", "所有者"],
  ["page", "页码"],
  ["pages", "抓取页数"],
  ["path", "页面路径或 ID"],
  ["period", "时间范围"],
  ["playlist", "播放列表 ID"],
  ["postcount", "文章数量"],
  ["profile", "个人主页"],
  ["project", "项目"],
  ["q", "搜索词"],
  ["query", "搜索条件"],
  ["radius", "搜索半径"],
  ["range", "范围"],
  ["region", "地区"],
  ["repo", "仓库"],
  ["repository", "仓库"],
  ["section", "栏目"],
  ["search", "搜索词"],
  ["site", "站点"],
  ["slug", "页面标识"],
  ["sort", "排序方式"],
  ["sorting", "排序方式"],
  ["source", "来源"],
  ["state", "地区或状态"],
  ["status", "状态"],
  ["tag", "标签"],
  ["tags", "标签"],
  ["tld", "国家或地区"],
  ["token", "访问令牌"],
  ["topic", "话题"],
  ["type", "类型"],
  ["uid", "用户 ID"],
  ["uploader", "上传者"],
  ["uri", "页面地址"],
  ["url", "页面地址"],
  ["user", "用户名"],
  ["userid", "用户 ID"],
  ["username", "用户名"],
  ["video", "视频类型"],
  ["year", "年份"],
  ["zip", "邮政编码"],
]);

const PARAMETER_EXAMPLES = new Map([
  ["account", "alice"],
  ["artist", "909253"],
  ["branch", "main"],
  ["category", "technology"],
  ["channel", "news"],
  ["city", "shanghai"],
  ["country", "cn"],
  ["date", "2026-07-26"],
  ["domain", "example.com"],
  ["id", "123456"],
  ["keyword", "人工智能"],
  ["lang", "zh"],
  ["language", "zh-CN"],
  ["limit", "20"],
  ["page", "1"],
  ["pages", "1"],
  ["q", "人工智能"],
  ["query", "人工智能"],
  ["region", "beijing"],
  ["repo", "openai-python"],
  ["sort", "latest"],
  ["tag", "AI"],
  ["topic", "artificial-intelligence"],
  ["uid", "12345678"],
  ["url", "https://example.com/page"],
  ["user", "alice"],
  ["userid", "12345678"],
  ["username", "alice"],
  ["year", "2026"],
]);

const SENSITIVE_PARAMETER_PATTERN = /(authorization|clientsecret|cookie|credential|oauth|password|passwd|secret|session|signature|token)/iu;

function sha256(value) {
  const source = Buffer.isBuffer(value) ? value : Buffer.from(String(value), "utf8");
  return crypto.createHash("sha256").update(source).digest("hex");
}

function text(value) {
  return String(value ?? "").trim();
}

function normalizedText(value) {
  return text(value).toLowerCase();
}

function normalizedParameterKey(value) {
  return text(value).replace(/[^A-Za-z0-9]/gu, "").toLowerCase();
}

function classPlatformKey(bridgeName) {
  return text(bridgeName)
    .replace(/Bridge$/u, "")
    .replace(/[^A-Za-z0-9]+/gu, "")
    .toLowerCase();
}

function slug(value) {
  return text(value)
    .normalize("NFKD")
    .toLowerCase()
    .replace(/[^a-z0-9]+/gu, "-")
    .replace(/^-+|-+$/gu, "");
}

function normalizedHost(value) {
  try {
    return new URL(text(value)).hostname
      .toLowerCase()
      .replace(/^www\./u, "")
      .replace(/\.$/u, "");
  } catch {
    return "";
  }
}

function normalizedHomeUrl(value) {
  try {
    const url = new URL(text(value));
    if (!["http:", "https:"].includes(url.protocol)) return null;
    url.hash = "";
    return url.toString();
  } catch {
    return null;
  }
}

function stableId(identity, base, occupied) {
  let offset = BigInt(`0x${sha256(identity).slice(0, 15)}`) % ID_RANGE;
  let candidate = String(base + offset);
  while (occupied.has(candidate)) {
    offset = (offset + 1n) % ID_RANGE;
    candidate = String(base + offset);
  }
  occupied.add(candidate);
  return Number(candidate);
}

function groupedUniqueIndex(items, keyResolver) {
  const result = new Map();
  for (const item of items) {
    const key = keyResolver(item);
    if (!key) continue;
    const values = result.get(key) || [];
    values.push(item);
    result.set(key, values);
  }
  return result;
}

function exactContextKey(bridgeName, contextName) {
  return `${text(bridgeName)}/${text(contextName) || "default"}`;
}

function channelProviderType(channel) {
  return normalizedText(channel?.f_config_json?.providerType);
}

function existingBridgeContexts(catalog) {
  return new Set(catalog.channels
    .filter((channel) => channelProviderType(channel) === "rss-bridge")
    .map((channel) => exactContextKey(
      channel.f_config_json?.bridgeName,
      channel.f_config_json?.referenceBridgeContext || channel.f_config_json?.bridgeContext,
    )));
}

function inferInspirationType(bridgeName, bridge, contextName) {
  const source = [
    bridgeName,
    bridge.name,
    bridge.description,
    contextName,
  ].map(normalizedText).join(" ");
  if (/(twitter|mastodon|misskey|reddit|facebook|instagram|bluesky|telegram|discord|forum|social)/u.test(source)) {
    return "social";
  }
  if (/(podcast|audio|music|radio|soundcloud|bandcamp|mixcloud|audiothek)/u.test(source)) {
    return "audio";
  }
  if (/(photo|image|picture|wallpaper|artstation|deviantart|flickr|pixiv|danbooru|gelbooru|gallery)/u.test(source)) {
    return "image";
  }
  if (/(video|youtube|twitch|vimeo|dailymotion|peertube|mediathek|movie|trailer)/u.test(source)) {
    return "video";
  }
  return "article";
}

function categoryKeysFor(type) {
  return {
    article: ["general"],
    social: ["social"],
    image: ["photo"],
    video: ["video"],
    audio: ["music"],
  }[type] || ["general"];
}

function platformTypeFor(type) {
  return type === "social" ? "social" : "media";
}

function sourceChineseTitle(metadata) {
  return [metadata?.name, metadata?.title]
    .map(text)
    .find((value) => /[\u3400-\u9fff]/u.test(value) && [...value].length <= 24) || "";
}

function parameterTitle(key, metadata, context = "") {
  const normalizedKey = normalizedParameterKey(key);
  const originalDescription = sourceDescription(metadata);
  if (normalizedKey === "id" && /gist/iu.test(`${context} ${originalDescription}`)) {
    return "Gist 内容 ID";
  }
  const semanticTitle = semanticParameterTitle({
    key,
    description: originalDescription,
    context,
    type: metadata?.type,
  });
  if (semanticTitle) return semanticTitle;
  const mapped = PARAMETER_TITLES.get(normalizedKey);
  if (mapped) return mapped;
  const chineseTitle = sourceChineseTitle(metadata);
  if (chineseTitle) return chineseTitle;
  const source = [metadata?.name, metadata?.title, metadata?.description]
    .map(normalizedText)
    .join(" ");
  const rules = [
    [/\b(user|username|author|account|creator|profile)\b/u, "用户名或账号"],
    [/\b(channel|column|section)\b/u, "频道或栏目"],
    [/\b(category|department)\b/u, "分类或栏目"],
    [/\b(tag|flair|label)\b/u, "标签"],
    [/\b(keyword|query|search|term|words?)\b/u, "搜索词"],
    [/\b(repository|repo|project)\b/u, "仓库或项目"],
    [/\b(url|uri|link|address|path)\b/u, "页面地址"],
    [/\b(sort|order)\b/u, "排序方式"],
    [/\b(time|period|range|days?)\b/u, "时间范围"],
    [/\b(limit|count|number|amount|maximum|max)\b/u, "返回数量"],
    [/\b(price)\b/u, "价格"],
    [/\b(image|picture|photo|banner)\b/u, "图片选项"],
    [/\b(video|trailer)\b/u, "视频选项"],
    [/\b(language|locale)\b/u, "语言"],
    [/\b(country|region|city|location|postal|zip)\b/u, "国家或地区"],
    [/\b(type|mode|style|format|filter)\b/u, "类型或筛选方式"],
  ];
  const matched = rules.find(([pattern]) => pattern.test(source));
  if (matched) return matched[1];
  if (normalizedKey.endsWith("id")) return "目标 ID";
  if (metadata?.type === "checkbox") return "功能开关";
  if (metadata?.type === "list") return "选择项";
  if (metadata?.type === "number") return "数值";
  return `参数（${text(key)}）`;
}

function sourceDescription(metadata) {
  return [metadata?.name, metadata?.title, metadata?.description]
    .map(text)
    .filter(Boolean)
    .join("；");
}

function parameterExample(key, metadata) {
  const configured = text(metadata?.exampleValue);
  if (configured) return configured;
  if (metadata?.defaultValue !== undefined && metadata?.defaultValue !== null) {
    const defaultValue = text(metadata.defaultValue);
    if (defaultValue && defaultValue !== "checked") return defaultValue;
  }
  return PARAMETER_EXAMPLES.get(normalizedParameterKey(key)) || "";
}

function parameterOptions(metadata) {
  const configured = Array.isArray(metadata?.options)
    ? metadata.options
      .map((option) => ({
        label: text(option?.label || option?.value),
        value: text(option?.value),
      }))
      .filter((option) => option.label && option.value)
    : [];
  if (configured.length > 0) return configured;
  if (metadata?.type === "checkbox") {
    return [
      { label: "开启", value: "true" },
      { label: "关闭", value: "false" },
    ];
  }
  return [];
}

function normalizedDefaultValue(metadata, options = parameterOptions(metadata)) {
  const configured = metadata?.defaultValue;
  if (configured === undefined || configured === null || configured === "") return "";
  if (configured === "checked") return "true";
  const source = text(configured);
  const exactValue = options.find((option) => option.value === source);
  if (exactValue) return exactValue.value;
  const matchingLabel = options.find((option) => normalizedText(option.label) === normalizedText(source));
  return matchingLabel ? matchingLabel.value : source;
}

function hasParameterDefault(metadata) {
  return normalizedDefaultValue(metadata) !== "";
}

function parameterDescription(platformName, key, title, metadata, required) {
  const normalizedKey = normalizedParameterKey(key);
  let description;
  if (SENSITIVE_PARAMETER_PATTERN.test(normalizedKey)) {
    description = `填写${platformName}所需的${title}；该值只保存到当前工作区的订阅渠道。`;
  } else if (metadata?.type === "list") {
    description = `选择${platformName}该订阅支持的${title}。`;
  } else if (metadata?.type === "checkbox") {
    description = `选择是否启用${platformName}该订阅的${title}。`;
  } else if (/(url|uri|path|site|slug|user|account|channel|category|tag|id)$/u.test(normalizedKey)) {
    description = `填写${platformName}该订阅所需的${title}，可从目标页面地址或页面资料中找到。`;
  } else {
    description = `填写${platformName}该订阅所需的${title}。`;
  }
  return required ? description : `${description}该参数可选，不确定时可留空。`;
}

function mergedContextParameters(bridge, contextName) {
  const globalParameters = contextName === "global"
    ? {}
    : bridge.contexts?.global?.parameters || {};
  const contextParameters = bridge.contexts?.[contextName]?.parameters || {};
  return { ...globalParameters, ...contextParameters };
}

function flattenRuntimeOptions(values, prefix = []) {
  if (!values || typeof values !== "object" || Array.isArray(values)) return [];
  return Object.entries(values).flatMap(([label, value]) => {
    if (value && typeof value === "object" && !Array.isArray(value)) {
      return flattenRuntimeOptions(value, [...prefix, label]);
    }
    return [{
      label: [...prefix, label].join(" / "),
      value: text(value),
    }];
  });
}

function normalizeRuntimeParameter(metadata) {
  const source = metadata && typeof metadata === "object" && !Array.isArray(metadata)
    ? metadata
    : {};
  return {
    name: text(source.name),
    title: text(source.title),
    description: text(source.description),
    type: text(source.type) || "text",
    required: source.required === true,
    defaultValue: source.defaultValue ?? "",
    exampleValue: source.exampleValue ?? "",
    pattern: text(source.pattern),
    options: flattenRuntimeOptions(source.values),
  };
}

function normalizeRuntimeParameterSet(value) {
  const sets = Array.isArray(value) ? value : [value];
  return Object.fromEntries(sets.flatMap((set) => (
    set && typeof set === "object" && !Array.isArray(set)
      ? Object.entries(set).map(([key, metadata]) => [key, normalizeRuntimeParameter(metadata)])
      : []
  )));
}

function runtimeBridge(runtimeSnapshot, bridgeName) {
  const bridges = runtimeSnapshot?.bridges || {};
  const direct = bridges[bridgeName];
  if (direct) return direct;
  const alias = RUNTIME_BRIDGE_ALIASES.get(normalizedText(bridgeName));
  if (alias && bridges[alias]) return bridges[alias];
  const matchedKey = Object.keys(bridges).find((key) => normalizedText(key) === normalizedText(bridgeName));
  return matchedKey ? bridges[matchedKey] : null;
}

function runtimeContextParameters(bridge, contextName) {
  if (!bridge) return null;
  const contexts = bridge.parameters;
  if (Array.isArray(contexts)) {
    return ["default", "0"].includes(normalizedText(contextName))
      ? normalizeRuntimeParameterSet(contexts)
      : null;
  }
  if (!contexts || typeof contexts !== "object") return null;
  const globalParameters = normalizeRuntimeParameterSet(contexts.global);
  if (normalizedText(contextName) === "global") return globalParameters;
  const exactKey = Object.keys(contexts).find(
    (key) => normalizedText(key) === normalizedText(contextName),
  );
  const defaultKey = ["default", "0"].includes(normalizedText(contextName))
    ? Object.keys(contexts).find((key) => ["default", "0", ""].includes(normalizedText(key)))
    : null;
  const resolvedKey = exactKey || defaultKey;
  if (resolvedKey == null) return null;
  return { ...globalParameters, ...normalizeRuntimeParameterSet(contexts[resolvedKey]) };
}

function runtimeContextExists(bridge, contextName) {
  if (!bridge) return false;
  const contexts = bridge.parameters;
  if (Array.isArray(contexts)) {
    return ["default", "0"].includes(normalizedText(contextName));
  }
  if (!contexts || typeof contexts !== "object") return false;
  if (Object.keys(contexts).some((key) => normalizedText(key) === normalizedText(contextName))) {
    return true;
  }
  return ["default", "0"].includes(normalizedText(contextName))
    && Object.keys(contexts).some((key) => ["default", "0", ""].includes(normalizedText(key)));
}

function isSharedGlobalContext(bridge, contextName) {
  if (normalizedText(contextName) !== "global") return false;
  const contexts = bridge?.parameters;
  return contexts && typeof contexts === "object" && !Array.isArray(contexts)
    && Object.keys(contexts).some((key) => normalizedText(key) !== "global");
}

function effectiveBridge(referenceBridge, runtime, contextName) {
  const parameters = runtimeContextParameters(runtime, contextName);
  return {
    ...referenceBridge,
    name: text(runtime?.name) || referenceBridge.name,
    uri: text(runtime?.uri) || referenceBridge.uri,
    description: text(runtime?.description) || referenceBridge.description,
    contexts: {
      [contextName]: {
        parameters: parameters || mergedContextParameters(referenceBridge, contextName),
      },
    },
  };
}

function templateSchema(platformName, parameters, contextName = "") {
  const required = Object.entries(parameters)
    .filter(([, metadata]) => metadata?.required === true && !hasParameterDefault(metadata))
    .map(([key]) => key);
  return {
    type: "object",
    required,
    properties: Object.fromEntries(Object.entries(parameters).map(([key, metadata]) => {
      const originalDescription = sourceDescription(metadata);
      const title = parameterTitle(key, metadata, `${platformName} ${contextName}`);
      const example = parameterExample(key, metadata);
      const options = parameterOptions(metadata);
      const property = {
        type: "string",
        minLength: required.includes(key) ? 1 : 0,
        title,
        description: parameterDescription(
          platformName,
          key,
          title,
          metadata,
          required.includes(key),
        ),
        placeholder: example ? `例如：${example}` : `请输入${title}`,
        example,
      };
      if (originalDescription) property.sourceDescription = originalDescription;
      if (isSensitiveParameter({ key, title, description: originalDescription })) {
        property.sensitive = true;
      }
      const defaultValue = normalizedDefaultValue(metadata, options);
      if (defaultValue !== "") property.default = defaultValue;
      if (options.length > 0) property.options = options;
      if (text(metadata?.pattern)) property.pattern = text(metadata.pattern);
      return [key, property];
    })),
  };
}

function loadChannelOverrides() {
  const overrides = JSON.parse(fs.readFileSync(channelOverridesPath, "utf8"));
  if (overrides.schemaVersion !== "rss-bridge-channel-overrides-v1") {
    throw new Error(`Unsupported RSS-Bridge channel overrides: ${overrides.schemaVersion}`);
  }
  return {
    sourceRepairs: overrides.sourceRepairs || {},
    requiredParameters: overrides.requiredParameters || {},
    anyOfRequiredParameters: overrides.anyOfRequiredParameters || {},
  };
}

function applyRequiredParameterOverrides(schema, requiredKeys, anyOfKeys) {
  const properties = schema?.properties || {};
  for (const key of [...requiredKeys, ...anyOfKeys]) {
    if (!Object.hasOwn(properties, key)) {
      throw new Error(`RSS-Bridge required parameter is missing from schema: ${key}`);
    }
  }
  const required = [...new Set([...(schema.required || []), ...requiredKeys])];
  const result = { ...schema, required };
  for (const key of required) {
    const optionalSuffix = "该参数可选，不确定时可留空。";
    const description = text(result.properties[key]?.description);
    result.properties[key] = {
      ...result.properties[key],
      minLength: Math.max(1, Number(result.properties[key]?.minLength) || 0),
      description: `${description.replace(optionalSuffix, "")}该参数必填。`,
    };
    delete result.properties[key].default;
  }
  if (anyOfKeys.length > 0) result.anyOfRequired = [...new Set(anyOfKeys)];
  return result;
}

function applySourceRepair(config, schema, repair) {
  if (!repair) return { config, schema };
  const runtimeProviderType = text(repair.providerType).toLowerCase();
  if (!new Set(["direct", "rsshub"]).has(runtimeProviderType)) {
    throw new Error(`Unsupported RSS-Bridge repair provider: ${runtimeProviderType}`);
  }
  const repaired = {
    ...config,
    runtimeProviderType,
    sourceRepair: {
      reasonCode: text(repair.reasonCode) || "rss_bridge_source_repaired",
      originalProviderType: "rss-bridge",
    },
  };
  if (runtimeProviderType === "direct") {
    const feedUrl = text(repair.feedUrl);
    const feedUrlTemplate = text(repair.feedUrlTemplate);
    if (feedUrl && feedUrlTemplate) {
      throw new Error("RSS-Bridge repair must use feedUrl or feedUrlTemplate, not both");
    }
    if (feedUrl) {
      if (!normalizedHomeUrl(feedUrl)) throw new Error(`Invalid RSS-Bridge repair Feed URL: ${feedUrl}`);
      repaired.feedUrl = feedUrl;
      repaired.feedUrlTemplate = feedUrl;
    } else {
      const placeholders = [...feedUrlTemplate.matchAll(/\{([A-Za-z][A-Za-z0-9_]*)\}/gu)]
        .map((match) => match[1]);
      const properties = schema?.properties || {};
      if (placeholders.length === 0
          || placeholders.some((key) => !Object.hasOwn(properties, key))
          || !normalizedHomeUrl(feedUrlTemplate.replace(/\{[^}]+\}/gu, "example"))) {
        throw new Error(`Invalid RSS-Bridge repair Feed URL template: ${feedUrlTemplate}`);
      }
      repaired.feedUrlTemplate = feedUrlTemplate;
      delete repaired.feedUrl;
    }
    delete repaired.routeTemplate;
  } else {
    const route = text(repair.route);
    if (!route.startsWith("/") || /[:*{}]/u.test(route)) {
      throw new Error(`Invalid RSS-Bridge repair RSSHub route: ${route}`);
    }
    repaired.route = route;
    repaired.routeTemplate = route;
    delete repaired.feedUrl;
    delete repaired.feedUrlTemplate;
  }
  if (repair.clearParameters === true) {
    repaired.parameters = [];
    repaired.templateCompilation = {
      ...repaired.templateCompilation,
      declaredParameters: [],
      optionalParameters: [],
      requiredParameters: [],
    };
    return {
      config: repaired,
      schema: { type: "object", required: [], properties: {} },
    };
  }
  return { config: repaired, schema };
}

function contextDisplayName(bridge, contextName) {
  const bridgeName = text(bridge.name) || "RSS-Bridge";
  if (["default", "global"].includes(normalizedText(contextName))) return bridgeName;
  return `${bridgeName} - ${text(contextName)}`;
}

function channelKey(platformKey, bridgeName, contextName) {
  const identity = `rss-bridge:${bridgeName}:${contextName}`;
  const suffix = sha256(identity).slice(0, 12);
  const platform = slug(platformKey).slice(0, 36) || "platform";
  const channel = slug(`bridge-${bridgeName}-${contextName}`).slice(0, 54) || "bridge";
  const prefix = `catalog-rss-${platform}-${channel}`;
  return `${prefix.slice(0, MAX_CHANNEL_KEY_LENGTH - suffix.length - 1)}-${suffix}`;
}

function createPlatform(bridgeName, bridge, id, sortWeight) {
  const platformKey = classPlatformKey(bridgeName) || `rssbridge${sha256(bridgeName).slice(0, 12)}`;
  const platformName = text(bridge.name)
    || text(bridgeName).replace(/Bridge$/u, "")
    || "RSS-Bridge 来源";
  const type = inferInspirationType(bridgeName, bridge, "");
  return {
    f_id: id,
    f_home_url: normalizedHomeUrl(bridge.uri),
    f_meta_json: {
      sourceClassification: {
        method: "rss_bridge_catalog",
        categoryKeys: categoryKeysFor(type),
      },
    },
    f_alias_json: [],
    f_heat_weight: 0.95,
    f_sort_weight: sortWeight,
    f_platform_key: platformKey,
    f_platform_name: platformName,
    f_platform_type: platformTypeFor(type),
    f_default_region: "global",
    f_default_language: "multi",
    f_default_timezone: "UTC",
    f_lifecycle_status: "active",
  };
}

function createChannel({
  id,
  platform,
  bridgeName,
  bridge,
  contextName,
  sortWeight,
}) {
  const parameters = mergedContextParameters(bridge, contextName);
  const parameterKeys = Object.keys(parameters);
  const schema = templateSchema(platform.f_platform_name, parameters, contextName);
  const inspirationType = inferInspirationType(bridgeName, bridge, contextName);
  const displayName = contextDisplayName(bridge, contextName);
  const config = {
    route: bridgeName,
    bridgeName,
    parameters: parameterKeys,
    sourceKind: "rss",
    sourceName: displayName,
    providerType: "rss-bridge",
    bridgeContext: contextName,
    schemaVersion: "inspiration-channel-v1",
    hotlistEnabled: false,
    subscriptionEnabled: true,
    templateCompilation: {
      route: bridgeName,
      errors: [],
      compiled: true,
      warnings: [],
      placeholders: [],
      wildcardCount: 0,
      declaredParameters: parameterKeys,
      optionalParameters: parameterKeys.filter((key) => !schema.required.includes(key)),
      requiredParameters: schema.required,
      missingDeclarations: [],
    },
    requiresInstantiation: true,
  };
  return {
    f_id: id,
    f_home_url: normalizedHomeUrl(bridge.uri) || platform.f_home_url,
    f_priority: 600,
    f_auth_mode: "none",
    f_meta_json: {
      rankingRss: "否",
      providerType: "rss-bridge",
      heatCredibility: 0.85,
      recommendedInspirationTypeLocked: true,
      sourceClassification: {
        confidence: "medium",
        categoryKeys: categoryKeysFor(inspirationType),
        canonicalPlatformKey: platform.f_platform_key,
        canonicalPlatformName: platform.f_platform_name,
      },
    },
    f_entry_type: "bridge_template",
    f_followable: false,
    f_source_url: null,
    f_channel_key: channelKey(platform.f_platform_key, bridgeName, contextName),
    f_config_hash: sha256(JSON.stringify(config)),
    f_config_json: config,
    f_heat_weight: 1,
    f_platform_id: platform.f_id,
    f_sort_weight: sortWeight,
    f_source_kind: "rss",
    f_adapter_code: "generic_rss",
    f_channel_name: displayName,
    f_collect_mode: "rss",
    f_source_scope: "system",
    f_config_status: "ready",
    f_collect_policy: "manual",
    f_compliance_json: {
      reasonCode: "rss_bridge_template_catalogued",
    },
    f_hotlist_enabled: false,
    f_icon_source_url: null,
    f_manual_required: false,
    f_region_override: null,
    f_source_url_hash: null,
    f_icon_storage_key: null,
    f_lifecycle_status: "paused",
    f_template_version: "rss-bridge-2025-08-05",
    f_compliance_status: "allowed",
    f_language_override: null,
    f_timezone_override: null,
    f_is_primary_hotlist: false,
    f_channel_description: `${displayName}订阅模板，填写必要参数后即可订阅。`,
    f_template_channel_id: null,
    f_subscription_enabled: true,
    f_template_schema_json: schema,
    f_config_schema_version: "inspiration-channel-v1",
    f_credential_profile_key: "none",
    f_manual_required_reason: "none",
    f_instance_parameter_hash: null,
    f_refresh_interval_seconds: 3600,
    f_recommended_inspiration_type: inspirationType,
    f_subscription_catalog_visible: true,
  };
}

function assertSupportedInputs(catalog, snapshot) {
  if (catalog.schemaVersion !== "canonical-inspiration-channel-catalog-v1") {
    throw new Error(`Unsupported canonical catalog: ${catalog.schemaVersion}`);
  }
  const payload = {
    schemaVersion: catalog.schemaVersion,
    platforms: catalog.platforms,
    channels: catalog.channels,
  };
  if (catalog.catalogHash !== sha256(JSON.stringify(payload))) {
    throw new Error("Canonical channel catalog hash mismatch");
  }
  if (snapshot.schemaVersion !== "rss-bridge-parameter-catalog-v1"
      || snapshot.sourceVersion !== "rss-bridge-2025-08-05") {
    throw new Error(`Unsupported RSS-Bridge snapshot: ${snapshot.schemaVersion}`);
  }
  if (snapshot.parseErrors?.length > 0) {
    throw new Error(`RSS-Bridge snapshot contains ${snapshot.parseErrors.length} parse errors`);
  }
}

function assertExistingObjectsUnchanged(before, after, label, keyField) {
  const afterByKey = new Map(after.map((item) => [String(item[keyField]), item]));
  for (const item of before) {
    const key = String(item[keyField]);
    const current = afterByKey.get(key);
    if (!current) throw new Error(`Existing ${label} removed: ${key}`);
    if (sha256(JSON.stringify(item)) !== sha256(JSON.stringify(current))) {
      throw new Error(`Existing ${label} changed: ${key}`);
    }
  }
}

function supplementCatalog(catalog, snapshot) {
  const coveredBefore = existingBridgeContexts(catalog);
  const missing = [];
  for (const [bridgeName, bridge] of Object.entries(snapshot.bridges).sort()) {
    for (const contextName of Object.keys(bridge.contexts).sort()) {
      if (!coveredBefore.has(exactContextKey(bridgeName, contextName))) {
        missing.push({ bridgeName, bridge, contextName });
      }
    }
  }

  const missingBridgeNames = [...new Set(missing.map((item) => item.bridgeName))].sort();
  const existingBridgePlatform = new Map();
  for (const channel of catalog.channels) {
    if (channelProviderType(channel) !== "rss-bridge") continue;
    const bridgeName = text(channel.f_config_json?.bridgeName);
    if (bridgeName && !existingBridgePlatform.has(bridgeName)) {
      existingBridgePlatform.set(bridgeName, channel.f_platform_id);
    }
  }
  const platformById = new Map(catalog.platforms.map((platform) => [
    String(platform.f_id),
    platform,
  ]));
  const platformByKey = new Map(catalog.platforms.map((platform) => [
    normalizedText(platform.f_platform_key),
    platform,
  ]));
  const platformsByName = groupedUniqueIndex(
    catalog.platforms,
    (platform) => normalizedText(platform.f_platform_name),
  );
  const platformsByHost = groupedUniqueIndex(
    catalog.platforms,
    (platform) => normalizedHost(platform.f_home_url),
  );
  const occupiedPlatformIds = new Set(catalog.platforms.map((platform) => String(platform.f_id)));
  const occupiedChannelIds = new Set(catalog.channels.map((channel) => String(channel.f_id)));
  const newPlatforms = [];
  const bridgePlatforms = new Map();
  const mappingCounts = {
    existingBridge: 0,
    platformKey: 0,
    platformName: 0,
    host: 0,
    newPlatform: 0,
  };
  const platformSortWeight = Math.max(0, ...catalog.platforms.map(
    (platform) => Number(platform.f_sort_weight) || 0,
  ));

  for (const bridgeName of missingBridgeNames) {
    const bridge = snapshot.bridges[bridgeName];
    let platform;
    let mappingMethod;
    const bridgePlatformId = existingBridgePlatform.get(bridgeName);
    if (bridgePlatformId != null) {
      platform = platformById.get(String(bridgePlatformId));
      mappingMethod = "existingBridge";
    }
    if (!platform) {
      platform = platformByKey.get(classPlatformKey(bridgeName));
      mappingMethod = platform ? "platformKey" : mappingMethod;
    }
    if (!platform) {
      const nameMatches = platformsByName.get(normalizedText(bridge.name)) || [];
      if (nameMatches.length === 1) {
        [platform] = nameMatches;
        mappingMethod = "platformName";
      }
    }
    if (!platform) {
      const hostMatches = platformsByHost.get(normalizedHost(bridge.uri)) || [];
      if (hostMatches.length === 1) {
        [platform] = hostMatches;
        mappingMethod = "host";
      }
    }
    if (!platform) {
      const id = stableId(`rss-bridge-platform:${bridgeName}`, PLATFORM_ID_BASE, occupiedPlatformIds);
      platform = createPlatform(
        bridgeName,
        bridge,
        id,
        platformSortWeight + newPlatforms.length + 1,
      );
      if (platformByKey.has(normalizedText(platform.f_platform_key))) {
        throw new Error(`Generated platform key conflicts: ${platform.f_platform_key}`);
      }
      newPlatforms.push(platform);
      platformById.set(String(platform.f_id), platform);
      platformByKey.set(normalizedText(platform.f_platform_key), platform);
      mappingMethod = "newPlatform";
    }
    bridgePlatforms.set(bridgeName, platform);
    mappingCounts[mappingMethod] += 1;
  }

  const channelSortWeight = Math.max(0, ...catalog.channels.map(
    (channel) => Number(channel.f_sort_weight) || 0,
  ));
  const existingChannelKeys = new Set(catalog.channels.map((channel) => channel.f_channel_key));
  const newChannels = missing.map((item, index) => {
    const channel = createChannel({
      id: stableId(
        `rss-bridge-channel:${item.bridgeName}:${item.contextName}`,
        CHANNEL_ID_BASE,
        occupiedChannelIds,
      ),
      platform: bridgePlatforms.get(item.bridgeName),
      bridgeName: item.bridgeName,
      bridge: item.bridge,
      contextName: item.contextName,
      sortWeight: channelSortWeight + index + 1,
    });
    if (existingChannelKeys.has(channel.f_channel_key)) {
      throw new Error(`Generated channel key conflicts: ${channel.f_channel_key}`);
    }
    existingChannelKeys.add(channel.f_channel_key);
    return channel;
  });

  const payload = {
    schemaVersion: catalog.schemaVersion,
    platforms: [...catalog.platforms, ...newPlatforms],
    channels: [...catalog.channels, ...newChannels],
  };
  const supplemented = {
    ...payload,
    catalogHash: sha256(JSON.stringify(payload)),
  };
  return {
    catalog: supplemented,
    addedPlatforms: newPlatforms.length,
    addedChannels: newChannels.length,
    mappingCounts,
  };
}

function loadValidationSnapshot() {
  if (!fs.existsSync(validationSnapshotPath)) return new Map();
  const snapshot = JSON.parse(fs.readFileSync(validationSnapshotPath, "utf8"));
  if (snapshot.schemaVersion !== "rss-bridge-live-validation-v1") {
    throw new Error(`Unsupported RSS-Bridge validation snapshot: ${snapshot.schemaVersion}`);
  }
  return new Map((snapshot.results || []).map((result) => [text(result.channelKey), result]));
}

function normalizeBatchChannel(
  channel,
  referenceSnapshot,
  runtimeSnapshot,
  validationByChannel,
  channelOverrides,
) {
  if (channel.f_template_version !== TEMPLATE_VERSION) return channel;
  const existingSchema = channel.f_template_schema_json || {};
  const existingParameterized = (existingSchema.required || []).length > 0
    || (existingSchema.anyOfRequired || []).length > 0;
  if (!existingParameterized) return channel;
  const bridgeName = text(channel.f_config_json?.bridgeName);
  const referenceContext = text(
    channel.f_config_json?.referenceBridgeContext || channel.f_config_json?.bridgeContext || "default",
  );
  const referenceBridge = referenceSnapshot.bridges?.[bridgeName];
  if (!referenceBridge) throw new Error(`RSS-Bridge reference missing: ${bridgeName}`);
  const runtime = runtimeBridge(runtimeSnapshot, bridgeName);
  const platform = {
    f_id: channel.f_platform_id,
    f_home_url: channel.f_home_url,
    f_platform_key: channel.f_meta_json?.sourceClassification?.canonicalPlatformKey || "platform",
    f_platform_name: channel.f_meta_json?.sourceClassification?.canonicalPlatformName || referenceBridge.name,
  };
  const bridge = effectiveBridge(referenceBridge, runtime, referenceContext);
  const rebuilt = createChannel({
    id: channel.f_id,
    platform,
    bridgeName,
    bridge,
    contextName: referenceContext,
    sortWeight: channel.f_sort_weight,
  });
  let schema = applyRequiredParameterOverrides(
    structuredClone(rebuilt.f_template_schema_json),
    channelOverrides.requiredParameters[channel.f_channel_key] || [],
    channelOverrides.anyOfRequiredParameters[channel.f_channel_key] || [],
  );
  const numericDefaultContext = /^\d+$/u.test(referenceContext);
  const sharedGlobal = isSharedGlobalContext(runtime, referenceContext);
  const internalTest = INTERNAL_TEST_BRIDGES.has(normalizedText(bridgeName));
  const runtimeAvailable = runtimeContextExists(runtime, referenceContext);
  const requiredConfigKeys = SERVER_CONFIGURATION_BRIDGES.get(normalizedText(bridgeName)) || [];
  const requiresServerConfiguration = requiredConfigKeys.length > 0;
  if (requiresServerConfiguration) {
    schema = {
      ...schema,
      serverPrerequisites: {
        providerType: "rss-bridge",
        requiredConfigKeys,
        descriptions: {},
        message: "该渠道除用户填写参数外，还需要部署管理员先配置 RSS-Bridge 服务端凭据或账号信息。",
      },
    };
  }
  const sourceRepair = channelOverrides.sourceRepairs[channel.f_channel_key];
  const baseConfig = {
    ...rebuilt.f_config_json,
    bridgeContext: numericDefaultContext ? "default" : referenceContext,
    referenceBridgeContext: referenceContext,
    runtimeCatalogPresent: runtimeAvailable,
    requiredProviderConfigKeys: requiredConfigKeys,
  };
  const repaired = applySourceRepair(baseConfig, schema, sourceRepair);
  schema = repaired.schema;
  repaired.config.templateCompilation = {
    ...repaired.config.templateCompilation,
    declaredParameters: Object.keys(schema.properties || {}),
    requiredParameters: schema.required || [],
    optionalParameters: Object.keys(schema.properties || {})
      .filter((key) => !(schema.required || []).includes(key)),
    ...(schema.anyOfRequired ? { anyOfRequiredParameters: schema.anyOfRequired } : {}),
  };
  const parameterized = schema.required.length > 0
    || (Array.isArray(schema.anyOfRequired) && schema.anyOfRequired.length > 0);
  const validation = validationByChannel.get(channel.f_channel_key);
  const config = {
    ...repaired.config,
    liveValidationEligible: runtimeAvailable
      && !sharedGlobal
      && !internalTest
      && !requiresServerConfiguration
      && !parameterized,
  };
  const configHash = sha256(JSON.stringify(config));
  const validationMatchesConfig = text(validation?.configHash) === configHash;
  const validationPassed = validationMatchesConfig
    && ["PASS", "PASS_WITH_FALLBACK"].includes(text(validation?.status).toUpperCase());
  const zeroInputVisible = !parameterized && validationPassed;
  const visible = runtimeAvailable
    && !sharedGlobal
    && !internalTest
    && !requiresServerConfiguration
    && (parameterized || zeroInputVisible);
  let validationStatus = validationMatchesConfig ? text(validation?.status).toUpperCase() : "";
  let reasonCode = validationMatchesConfig ? text(validation?.reasonCode) : "";
  if (!runtimeAvailable) {
    validationStatus = "REFERENCE_OBSOLETE";
    reasonCode = "rss_bridge_missing_from_runtime";
  } else if (internalTest) {
    validationStatus = "DISABLED";
    reasonCode = "rss_bridge_internal_test";
  } else if (sharedGlobal) {
    validationStatus = "DISABLED";
    reasonCode = "rss_bridge_shared_global_context";
  } else if (requiresServerConfiguration) {
    validationStatus = "REQUIRES_SERVER_CONFIGURATION";
    reasonCode = "rss_bridge_server_configuration_required";
  } else if (parameterized) {
    validationStatus = "REQUIRES_USER_PARAMETERS";
    reasonCode = "rss_bridge_user_parameters_required";
  } else if (!validationStatus) {
    validationStatus = "NOT_TESTED";
    reasonCode = "rss_bridge_live_validation_required";
  }
  return {
    ...channel,
    ...rebuilt,
    f_id: channel.f_id,
    f_platform_id: channel.f_platform_id,
    f_channel_key: channel.f_channel_key,
    f_config_json: config,
    f_config_hash: configHash,
    f_template_schema_json: schema,
    f_subscription_catalog_visible: visible,
    f_followable: false,
    f_collect_policy: "manual",
    f_lifecycle_status: visible ? "paused" : (runtimeAvailable ? "restricted" : "disabled"),
    f_manual_required: requiresServerConfiguration,
    f_manual_required_reason: requiresServerConfiguration
      ? "rss_bridge_server_configuration_required"
      : "none",
    f_channel_description: parameterized
      ? `${rebuilt.f_channel_name}订阅模板，填写标注的必要参数后即可订阅。`
      : `${rebuilt.f_channel_name}订阅模板；系统仅在真实抓取验证通过后展示。`,
    f_compliance_json: {
      reasonCode,
      providerType: "rss-bridge",
      validationStatus,
      validationEnvironment: text(validation?.validationEnvironment),
      validatedAt: text(validation?.completedAt),
      validationMessage: text(validation?.message),
      requiredConfigKeys,
      referenceContext,
      ...(sourceRepair ? {
        sourceRepairProviderType: text(sourceRepair.providerType),
        sourceRepairReasonCode: text(sourceRepair.reasonCode),
      } : {}),
    },
  };
}

function normalizeBatchCatalog(
  catalog,
  referenceSnapshot,
  runtimeSnapshot,
  validationByChannel,
  channelOverrides,
) {
  const channels = catalog.channels.map((channel) => (
    normalizeBatchChannel(
      channel,
      referenceSnapshot,
      runtimeSnapshot,
      validationByChannel,
      channelOverrides,
    )
  ));
  const payload = {
    schemaVersion: catalog.schemaVersion,
    platforms: catalog.platforms,
    channels,
  };
  return { ...payload, catalogHash: sha256(JSON.stringify(payload)) };
}

const availabilityBefore = fs.readFileSync(availabilityPath);
const availabilityHash = sha256(availabilityBefore);
const catalogBefore = JSON.parse(fs.readFileSync(catalogPath, "utf8"));
const snapshot = JSON.parse(fs.readFileSync(snapshotPath, "utf8"));
const runtimeSnapshot = JSON.parse(fs.readFileSync(runtimeSnapshotPath, "utf8"));
const validationByChannel = loadValidationSnapshot();
const channelOverrides = loadChannelOverrides();
assertSupportedInputs(catalogBefore, snapshot);

const protectedChannels = new Map(["dongchedi-hot", "xiaohongshu-hot"].map((channelKey) => {
  const channel = catalogBefore.channels.find((item) => item.f_channel_key === channelKey);
  if (!channel) throw new Error(`Protected channel missing: ${channelKey}`);
  return [channelKey, sha256(JSON.stringify(channel))];
}));
const result = supplementCatalog(catalogBefore, snapshot);
result.catalog = normalizeBatchCatalog(
  result.catalog,
  snapshot,
  runtimeSnapshot,
  validationByChannel,
  channelOverrides,
);
result.changedChannels = result.catalog.channels.filter((channel) => {
  const before = catalogBefore.channels.find((item) => item.f_channel_key === channel.f_channel_key);
  return before && sha256(JSON.stringify(before)) !== sha256(JSON.stringify(channel));
}).length;
assertExistingObjectsUnchanged(
  catalogBefore.platforms,
  result.catalog.platforms,
  "platform",
  "f_platform_key",
);
assertExistingObjectsUnchanged(
  catalogBefore.channels.filter((channel) => channel.f_template_version !== TEMPLATE_VERSION),
  result.catalog.channels,
  "channel",
  "f_channel_key",
);
for (const [channelKey, digest] of protectedChannels) {
  const channel = result.catalog.channels.find((item) => item.f_channel_key === channelKey);
  if (sha256(JSON.stringify(channel)) !== digest) {
    throw new Error(`Protected channel changed: ${channelKey}`);
  }
}
if (sha256(fs.readFileSync(availabilityPath)) !== availabilityHash) {
  throw new Error("Channel availability overrides changed during RSS-Bridge supplement");
}

const coveredAfter = existingBridgeContexts(result.catalog);
const allSnapshotContexts = Object.entries(snapshot.bridges).flatMap(([bridgeName, bridge]) => (
  Object.keys(bridge.contexts).map((contextName) => exactContextKey(bridgeName, contextName))
));
const missingAfter = allSnapshotContexts.filter((context) => !coveredAfter.has(context));
if (missingAfter.length > 0) {
  throw new Error(`RSS-Bridge contexts remain uncovered: ${missingAfter.slice(0, 10).join(", ")}`);
}

if (checkOnly && (result.addedPlatforms > 0 || result.addedChannels > 0 || result.changedChannels > 0)) {
  console.error(JSON.stringify({
    checkOnly,
    error: "RSS-Bridge catalog supplement is stale",
    missingContextCount: result.addedChannels,
    requiredPlatformCount: result.addedPlatforms,
  }, null, 2));
  process.exitCode = 1;
} else if (!checkOnly && (result.addedChannels > 0 || result.changedChannels > 0)) {
  fs.writeFileSync(catalogPath, `${JSON.stringify(result.catalog, null, 2)}\n`);
}

console.log(JSON.stringify({
  checkOnly,
  sourceVersion: snapshot.sourceVersion,
  bridgeCount: snapshot.bridgeCount,
  referenceContextCount: snapshot.contextCount,
  coveredContextCount: allSnapshotContexts.length - missingAfter.length,
  missingContextCount: missingAfter.length,
  addedPlatformCount: result.addedPlatforms,
  addedChannelCount: result.addedChannels,
  normalizedChannelCount: result.changedChannels,
  mappingCounts: result.mappingCounts,
  existingPlatformCountPreserved: catalogBefore.platforms.length,
  existingChannelCountPreserved: catalogBefore.channels.length,
  availabilityOverrideHash: availabilityHash,
  protectedChannels: [...protectedChannels.keys()],
  catalogHash: result.catalog.catalogHash,
}, null, 2));
