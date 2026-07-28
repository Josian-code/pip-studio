#!/usr/bin/env node

import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import {
  isGenericParameterTitle,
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
  "docs/product-planning/data/hotspot-reference-coverage/parameterized-channel-audit.snapshot.json",
);
const repair = process.argv.includes("--repair");
const checkOnly = process.argv.includes("--check");
const dbSqlArgument = process.argv.find((argument) => argument.startsWith("--write-db-sql="));
const dbSqlPath = dbSqlArgument ? path.resolve(dbSqlArgument.slice("--write-db-sql=".length)) : "";
const printProjectedIssues = process.argv.includes("--print-projected-issues");
const TWITTER_USER_TEMPLATE_KEY = "catalog-rss-twitter-twitter-user-id-routeparams-9cea64d294aa";
const YOUTUBE_CHANNEL_TEMPLATE_KEY = "youtube-channel-rss-template";
const GITLAB_SHARED_GLOBAL_TEMPLATE_KEY = "catalog-rss-gitlabissue-bridge-gitlabissuebridge-global-7982c7281fab";
const WECHAT2RSS_TEMPLATE_KEY = "catalog-rss-wechat-template-wechat-wechat2rss-a23851f46b32";
const WORDPRESS_TEMPLATE_KEY = "catalog-rss-wordpress-template-wordpress-site-eb01860926ca";
const ANIME1_ANIME_TEMPLATE_KEY = "catalog-rss-anime1-anime1anime-category-name-3c61d5fcdec4";
const ANIME1_SEARCH_TEMPLATE_KEY = "catalog-rss-anime1-anime1search-keyword-b0c8dcbe417d";
const PARAMETERIZED_ROUTE_REPAIRS = new Map([
  [
    ANIME1_ANIME_TEMPLATE_KEY,
    "/anime1/anime/:category/:name",
  ],
  [
    ANIME1_SEARCH_TEMPLATE_KEY,
    "/anime1/search/:keyword",
  ],
]);

function text(value) {
  return String(value ?? "").trim();
}

function list(value) {
  return Array.isArray(value) ? value.map(text).filter(Boolean) : [];
}

function sha256(value) {
  return crypto.createHash("sha256").update(String(value)).digest("hex");
}

function isParameterized(channel) {
  const schema = channel?.f_template_schema_json || {};
  return list(schema.required).length > 0 || list(schema.anyOfRequired).length > 0;
}

function serverPrerequisites(channel) {
  const runtimeRequirements = channel?.f_compliance_json?.runtimeRequirements
    || channel?.f_meta_json?.runtimeRequirements
    || {};
  const requiredConfigKeys = [...new Set([
    ...list(runtimeRequirements.requiredConfigKeys),
    ...list(channel?.f_compliance_json?.requiredConfigKeys),
    ...list(channel?.f_config_json?.requiredProviderConfigKeys),
  ])].sort();
  if (requiredConfigKeys.length === 0) return null;
  const providerType = text(channel?.f_config_json?.providerType) || "provider";
  const providerName = providerType === "rss-bridge" ? "RSS-Bridge" : "RSSHub";
  return {
    providerType,
    requiredConfigKeys,
    descriptions: runtimeRequirements.configDescriptions || {},
    message: `该渠道除用户填写参数外，还需要部署管理员先配置 ${providerName} 服务端凭据或账号信息。`,
  };
}

function replaceSemanticLabel(value, previousTitle, nextTitle) {
  const source = text(value);
  if (!source || !previousTitle || previousTitle === nextTitle) return source;
  return source.split(previousTitle).join(nextTitle);
}

function repairChannel(channel, platformName) {
  if (!isParameterized(channel)) return channel;
  const next = structuredClone(channel);
  const schema = next.f_template_schema_json || {};
  const route = text(next.f_config_json?.routeTemplate || next.f_config_json?.route);
  const context = `${platformName} ${text(next.f_channel_name)} ${route}`;
  const properties = schema.properties && typeof schema.properties === "object"
    ? schema.properties
    : {};
  for (const [key, propertyValue] of Object.entries(properties)) {
    const property = propertyValue && typeof propertyValue === "object" ? propertyValue : {};
    const sourceDescription = text(
      property.sourceDescription || property.markdownDescription || property.description,
    );
    const previousTitle = text(property.title);
    const semanticTitle = semanticParameterTitle({
      key,
      description: sourceDescription,
      context,
      type: property.type,
    });
    if (semanticTitle && semanticTitle !== previousTitle) {
      property.title = semanticTitle;
      property.description = replaceSemanticLabel(
        property.description,
        previousTitle,
        semanticTitle,
      );
      property.placeholder = replaceSemanticLabel(
        property.placeholder,
        previousTitle,
        semanticTitle,
      );
    }
    const finalTitle = text(property.title);
    if (finalTitle && !isGenericParameterTitle(finalTitle)) {
      for (const genericTitle of ["内容 ID", "目标 ID", "账号 ID", "订阅参数"]) {
        if (genericTitle === finalTitle) continue;
        property.description = replaceSemanticLabel(
          property.description,
          genericTitle,
          finalTitle,
        );
        property.placeholder = replaceSemanticLabel(
          property.placeholder,
          genericTitle,
          finalTitle,
        );
      }
    }
    if (isSensitiveParameter({ key, title: finalTitle, description: sourceDescription })) {
      property.sensitive = true;
    }
    if (Array.isArray(property.options)) {
      property.options = property.options.map((option) => {
        if (!option || typeof option !== "object") return option;
        const value = text(option.value);
        return { ...option, label: text(option.label) || value };
      }).filter((option) => option && typeof option === "object" && text(option.value));
    }
    properties[key] = property;
  }
  schema.properties = properties;
  const prerequisite = serverPrerequisites(next);
  if (prerequisite) schema.serverPrerequisites = prerequisite;
  else delete schema.serverPrerequisites;
  next.f_template_schema_json = schema;
  if (next.f_channel_key === TWITTER_USER_TEMPLATE_KEY) {
    const accountName = schema.properties?.id;
    if (accountName && typeof accountName === "object") {
      accountName.title = "X 账号名";
      accountName.example = "realDonaldTrump";
      accountName.description = "打开目标 X 账号主页，填写地址中 x.com/ 后面的账号名，不要包含 @。";
      accountName.placeholder = "例如：realDonaldTrump";
    }
    const route = text(next.f_config_json?.routeTemplate || next.f_config_json?.route);
    next.f_config_json = {
      ...next.f_config_json,
      route,
      routeTemplate: route,
      providerType: "rsshub",
    };
    delete next.f_config_json.bridgeName;
    delete next.f_config_json.bridgeContext;
    next.f_config_hash = sha256(JSON.stringify(next.f_config_json));
  }
  if (next.f_channel_key === YOUTUBE_CHANNEL_TEMPLATE_KEY) {
    const channelId = schema.properties?.channelId;
    if (channelId && typeof channelId === "object") {
      channelId.example = "UC_x5XG1OV2P6uZZ5FSM9Ttw";
      channelId.description = "填写 YouTube 频道 ID，通常以 UC 开头，可从频道主页或页面源码中找到。";
      channelId.placeholder = "例如：UC_x5XG1OV2P6uZZ5FSM9Ttw";
    }
  }
  if (next.f_channel_key === WECHAT2RSS_TEMPLATE_KEY) {
    const feedId = schema.properties?.feedId;
    if (feedId && typeof feedId === "object") {
      feedId.example = "90c827b8290310a96ef80a13df9dbcc06ab69892";
      feedId.description = "打开 WeChat2RSS 的公众号订阅页，从 Feed 地址中复制 /feed/ 和 .xml 之间的 ID。";
      feedId.placeholder = "例如：90c827b8290310a96ef80a13df9dbcc06ab69892";
    }
  }
  if (next.f_channel_key === WORDPRESS_TEMPLATE_KEY) {
    const site = schema.properties?.site;
    if (site && typeof site === "object") {
      site.title = "WordPress.com 子域名";
      site.example = "en.blog";
      site.description = "打开目标 WordPress.com 站点，填写地址中 .wordpress.com 前面的子域名。";
      site.placeholder = "例如：en.blog";
    }
  }
  if (next.f_channel_key === ANIME1_ANIME_TEMPLATE_KEY) {
    const category = schema.properties?.category;
    if (category && typeof category === "object") {
      category.example = "2024年夏季";
      category.description = "打开 Anime1 动画页面，填写地址中 /category/ 后的季度分类。";
      category.placeholder = "例如：2024年夏季";
    }
    const name = schema.properties?.name;
    if (name && typeof name === "object") {
      name.example = "神之塔-第二季";
      name.description = "打开 Anime1 动画页面，填写季度分类后面的动画名称。";
      name.placeholder = "例如：神之塔-第二季";
    }
  }
  if (next.f_channel_key === ANIME1_SEARCH_TEMPLATE_KEY) {
    const keyword = schema.properties?.keyword;
    if (keyword && typeof keyword === "object") {
      keyword.example = "神之塔";
      keyword.description = "填写希望持续订阅的 Anime1 搜索关键词。";
      keyword.placeholder = "例如：神之塔";
    }
  }
  const repairedRoute = PARAMETERIZED_ROUTE_REPAIRS.get(next.f_channel_key);
  if (repairedRoute) {
    next.f_config_json = {
      ...next.f_config_json,
      route: repairedRoute,
      routeTemplate: repairedRoute,
    };
    next.f_config_hash = sha256(JSON.stringify(next.f_config_json));
    next.f_meta_json = {
      ...next.f_meta_json,
      fullRoute: repairedRoute,
    };
  }
  if (next.f_channel_key === GITLAB_SHARED_GLOBAL_TEMPLATE_KEY) {
    next.f_subscription_catalog_visible = false;
    next.f_lifecycle_status = "restricted";
    next.f_manual_required = false;
    next.f_manual_required_reason = "none";
    next.f_config_json = {
      ...next.f_config_json,
      liveValidationEligible: false,
    };
    next.f_config_hash = sha256(JSON.stringify(next.f_config_json));
    next.f_compliance_status = "allowed";
    next.f_compliance_json = {
      reasonCode: "rss_bridge_shared_global_context",
      providerType: "rss-bridge",
      validationStatus: "DISABLED",
      validationEnvironment: "local-rss-bridge-live-audit-v1",
      validatedAt: "2026-07-26T16:47:21.162338Z",
      validationMessage: "",
      requiredConfigKeys: [],
      referenceContext: "global",
    };
  }
  return next;
}

function extractRouteParameters(route) {
  const parameters = [];
  const pattern = /:([A-Za-z0-9_]+)(?:[{]([^}]*)[}])?([?])?/gu;
  for (const match of text(route).matchAll(pattern)) {
    parameters.push({ key: match[1], optional: Boolean(match[3]) });
  }
  return parameters;
}

function auditChannel(channel) {
  const schema = channel.f_template_schema_json || {};
  const properties = schema.properties && typeof schema.properties === "object"
    ? schema.properties
    : {};
  const required = list(schema.required);
  const anyOfRequired = list(schema.anyOfRequired);
  const issues = [];
  for (const key of [...required, ...anyOfRequired]) {
    if (!Object.hasOwn(properties, key)) {
      issues.push({ code: "required_property_missing", parameter: key });
    }
  }
  for (const [key, propertyValue] of Object.entries(properties)) {
    const property = propertyValue && typeof propertyValue === "object" ? propertyValue : {};
    const title = text(property.title);
    const description = text(property.description);
    const placeholder = text(property.placeholder);
    const sourceDescription = text(property.sourceDescription || property.markdownDescription);
    if (!title) issues.push({ code: "title_missing", parameter: key });
    if (!description) issues.push({ code: "description_missing", parameter: key });
    if (!placeholder) issues.push({ code: "placeholder_missing", parameter: key });
    if (isGenericParameterTitle(title)) {
      issues.push({
        code: "parameter_title_still_generic",
        parameter: key,
        title,
        sourceDescription,
      });
    }
    if (isSensitiveParameter({ key, title, description: sourceDescription || description })
        && property.sensitive !== true) {
      issues.push({ code: "sensitive_parameter_not_masked", parameter: key });
    }
    if (property.options !== undefined) {
      const optionsValid = Array.isArray(property.options)
        && property.options.every((option) => (
          option && typeof option === "object" && text(option.value) && text(option.label)
        ));
      if (!optionsValid) issues.push({ code: "options_invalid", parameter: key });
    }
  }
  const providerType = text(channel.f_config_json?.providerType);
  const providerRoute = text(channel.f_config_json?.routeTemplate || channel.f_config_json?.route);
  if (providerRoute.startsWith("/") && providerType !== "rsshub") {
    issues.push({ code: "absolute_route_provider_must_be_rsshub", providerType, route: providerRoute });
  }
  if (channel.f_channel_key === GITLAB_SHARED_GLOBAL_TEMPLATE_KEY
      && (channel.f_subscription_catalog_visible !== false
        || channel.f_lifecycle_status !== "restricted")) {
    issues.push({ code: "shared_global_context_must_be_hidden" });
  }
  const expectedRoute = PARAMETERIZED_ROUTE_REPAIRS.get(channel.f_channel_key);
  if (expectedRoute && providerRoute !== expectedRoute) {
    issues.push({
      code: "parameterized_route_repair_missing",
      expectedRoute,
      route: providerRoute,
    });
  }
  if (providerType !== "rss-bridge") {
    const route = text(
      channel.f_config_json?.feedUrlTemplate
      || channel.f_config_json?.urlTemplate
      || channel.f_config_json?.routeTemplate
      || channel.f_config_json?.route,
    );
    for (const parameter of extractRouteParameters(route)) {
      if (!parameter.optional
          && !Object.hasOwn(properties, parameter.key)
          && !(parameter.key === "routeParams" && list(schema.routeParameterKeys).length > 0)) {
        issues.push({ code: "route_parameter_missing_from_schema", parameter: parameter.key });
      }
    }
  }
  const prerequisite = serverPrerequisites(channel);
  if (prerequisite) {
    const configuredKeys = list(schema.serverPrerequisites?.requiredConfigKeys).sort();
    if (JSON.stringify(configuredKeys) !== JSON.stringify(prerequisite.requiredConfigKeys)) {
      issues.push({ code: "server_prerequisite_missing" });
    }
  }
  return issues;
}

function catalogPayload(catalog) {
  return {
    schemaVersion: catalog.schemaVersion,
    platforms: catalog.platforms,
    channels: catalog.channels,
  };
}

function withCatalogHash(catalog) {
  const payload = catalogPayload(catalog);
  return { ...payload, catalogHash: sha256(JSON.stringify(payload)) };
}

function repairCatalog(catalog) {
  const platformNames = new Map(catalog.platforms.map((platform) => [
    String(platform.f_id),
    text(platform.f_platform_name),
  ]));
  const channels = catalog.channels.map((channel) => repairChannel(
    channel,
    platformNames.get(String(channel.f_platform_id)) || "平台",
  ));
  return withCatalogHash({ ...catalog, channels });
}

function protectedChannelHash(catalog) {
  const channels = catalog.channels
    .filter((channel) => !isParameterized(channel))
    .map((channel) => [channel.f_channel_key, sha256(JSON.stringify(channel))]);
  return {
    count: channels.length,
    hash: sha256(JSON.stringify(channels)),
    byKey: new Map(channels),
  };
}

function assertProtectedChannelsUnchanged(before, after) {
  const beforeProtected = protectedChannelHash(before);
  const afterProtected = protectedChannelHash(after);
  if (beforeProtected.count !== afterProtected.count || beforeProtected.hash !== afterProtected.hash) {
    throw new Error("Non-parameterized channels changed during parameter repair");
  }
  return beforeProtected;
}

function buildSnapshot(catalog) {
  const parameterized = catalog.channels.filter(isParameterized);
  const issues = parameterized.flatMap((channel) => auditChannel(channel).map((issue) => ({
    channelKey: channel.f_channel_key,
    channelName: channel.f_channel_name,
    providerType: text(channel.f_config_json?.providerType) || "direct",
    ...issue,
  })));
  const providerCounts = Object.fromEntries([...new Set(parameterized.map(
    (channel) => text(channel.f_config_json?.providerType) || "direct",
  ))].sort().map((providerType) => [
    providerType,
    parameterized.filter(
      (channel) => (text(channel.f_config_json?.providerType) || "direct") === providerType,
    ).length,
  ]));
  const prerequisites = parameterized
    .map((channel) => ({ channel, prerequisite: serverPrerequisites(channel) }))
    .filter((item) => item.prerequisite)
    .map(({ channel, prerequisite }) => ({
      channelKey: channel.f_channel_key,
      channelName: channel.f_channel_name,
      providerType: text(channel.f_config_json?.providerType),
      requiredConfigKeys: prerequisite.requiredConfigKeys,
    }));
  const protectedChannels = protectedChannelHash(catalog);
  return {
    schemaVersion: "parameterized-channel-audit-v1",
    catalogHash: catalog.catalogHash,
    parameterizedChannelCount: parameterized.length,
    providerCounts,
    serverPrerequisiteChannelCount: prerequisites.length,
    serverPrerequisiteChannels: prerequisites,
    protectedNonParameterizedChannelCount: protectedChannels.count,
    protectedNonParameterizedChannelHash: protectedChannels.hash,
    issueCount: issues.length,
    issues,
  };
}

function sqlLiteral(value) {
  return `'${String(value).replaceAll("'", "''")}'`;
}

function writeDatabasePatch(filePath, changedChannels) {
  const values = changedChannels.map((channel) => (
    `    (${sqlLiteral(channel.f_channel_key)}, `
      + `${sqlLiteral(JSON.stringify(channel.f_template_schema_json))}::jsonb, `
      + `${sqlLiteral(JSON.stringify(channel.f_config_json))}::jsonb, `
      + `${sqlLiteral(channel.f_config_hash)}, `
      + `${channel.f_subscription_catalog_visible === true}, `
      + `${sqlLiteral(channel.f_lifecycle_status)}, `
      + `${sqlLiteral(channel.f_compliance_status)}, `
      + `${sqlLiteral(JSON.stringify(channel.f_compliance_json))}::jsonb, `
      + `${channel.f_manual_required === true}, `
      + `${sqlLiteral(channel.f_manual_required_reason)}, `
      + `${sqlLiteral(JSON.stringify(channel.f_meta_json))}::jsonb)`
  ));
  const body = values.length > 0
    ? `INSERT INTO tmp_parameterized_channel_patch VALUES\n${values.join(",\n")};\n\n`
    : "";
  const sql = `\\set ON_ERROR_STOP on
BEGIN;

CREATE TEMP TABLE tmp_parameterized_channel_patch (
    f_channel_key varchar(128) PRIMARY KEY,
    f_template_schema_json jsonb NOT NULL,
    f_config_json jsonb NOT NULL,
    f_config_hash varchar(64) NOT NULL,
    f_subscription_catalog_visible boolean NOT NULL,
    f_lifecycle_status varchar(32) NOT NULL,
    f_compliance_status varchar(32) NOT NULL,
    f_compliance_json jsonb NOT NULL,
    f_manual_required boolean NOT NULL,
    f_manual_required_reason varchar(255) NOT NULL,
    f_meta_json jsonb NOT NULL
) ON COMMIT DROP;

${body}DO $$
DECLARE
    matched_count integer;
BEGIN
    SELECT COUNT(*) INTO matched_count
    FROM tb_inspiration_channel target
    JOIN tmp_parameterized_channel_patch patch
      ON patch.f_channel_key = target.f_channel_key
    WHERE target.f_source_scope = 'system'
      AND target.f_deleted = 0;
    IF matched_count <> ${changedChannels.length} THEN
        RAISE EXCEPTION 'Parameterized channel patch mismatch: expected %, matched %',
            ${changedChannels.length}, matched_count;
    END IF;
END
$$;

UPDATE tb_inspiration_channel target
SET f_template_schema_json = patch.f_template_schema_json,
    f_config_json = patch.f_config_json,
    f_config_hash = patch.f_config_hash,
    f_subscription_catalog_visible = patch.f_subscription_catalog_visible,
    f_lifecycle_status = patch.f_lifecycle_status,
    f_compliance_status = patch.f_compliance_status,
    f_compliance_json = patch.f_compliance_json,
    f_manual_required = patch.f_manual_required,
    f_manual_required_reason = patch.f_manual_required_reason,
    f_meta_json = patch.f_meta_json,
    f_update_time = CURRENT_TIMESTAMP
FROM tmp_parameterized_channel_patch patch
WHERE target.f_channel_key = patch.f_channel_key
  AND target.f_source_scope = 'system'
  AND target.f_deleted = 0
  AND (target.f_template_schema_json IS DISTINCT FROM patch.f_template_schema_json
    OR target.f_config_json IS DISTINCT FROM patch.f_config_json
    OR target.f_config_hash IS DISTINCT FROM patch.f_config_hash
    OR target.f_subscription_catalog_visible IS DISTINCT FROM patch.f_subscription_catalog_visible
    OR target.f_lifecycle_status IS DISTINCT FROM patch.f_lifecycle_status
    OR target.f_compliance_status IS DISTINCT FROM patch.f_compliance_status
    OR target.f_compliance_json IS DISTINCT FROM patch.f_compliance_json
    OR target.f_manual_required IS DISTINCT FROM patch.f_manual_required
    OR target.f_manual_required_reason IS DISTINCT FROM patch.f_manual_required_reason
    OR target.f_meta_json IS DISTINCT FROM patch.f_meta_json);

COMMIT;
`;
  fs.writeFileSync(filePath, sql);
}

if (repair && checkOnly) throw new Error("Use --repair or --check, not both");

const current = JSON.parse(fs.readFileSync(catalogPath, "utf8"));
const next = repairCatalog(current);
const protectedChannels = assertProtectedChannelsUnchanged(current, next);
const projectedSnapshot = buildSnapshot(next);
const currentByKey = new Map(current.channels.map((channel) => [channel.f_channel_key, channel]));
const changedChannels = next.channels.filter((channel) => (
  sha256(JSON.stringify(channel)) !== sha256(JSON.stringify(currentByKey.get(channel.f_channel_key)))
));
if (changedChannels.some((channel) => !isParameterized(channel))) {
  throw new Error("Repair attempted to change a non-parameterized channel");
}

if (repair && changedChannels.length > 0) {
  fs.writeFileSync(catalogPath, `${JSON.stringify(next, null, 2)}\n`);
}
if (dbSqlPath) {
  writeDatabasePatch(dbSqlPath, changedChannels);
}

const finalCatalog = repair ? next : current;
const finalSnapshot = buildSnapshot(finalCatalog);
const snapshotSource = `${JSON.stringify(finalSnapshot, null, 2)}\n`;
if (checkOnly) {
  const currentSnapshot = fs.existsSync(snapshotPath) ? fs.readFileSync(snapshotPath, "utf8") : "";
  if (changedChannels.length > 0 || currentSnapshot !== snapshotSource || finalSnapshot.issueCount > 0) {
    console.error(JSON.stringify({
      error: "Parameterized channel catalog or audit snapshot is stale",
      repairableChannelCount: changedChannels.length,
      issueCount: finalSnapshot.issueCount,
    }, null, 2));
    process.exitCode = 1;
  }
} else {
  fs.writeFileSync(snapshotPath, snapshotSource);
}

console.log(JSON.stringify({
  repair,
  checkOnly,
  parameterizedChannelCount: finalSnapshot.parameterizedChannelCount,
  providerCounts: finalSnapshot.providerCounts,
  changedChannelCount: changedChannels.length,
  serverPrerequisiteChannelCount: finalSnapshot.serverPrerequisiteChannelCount,
  issueCount: finalSnapshot.issueCount,
  projectedIssueCount: projectedSnapshot.issueCount,
  protectedNonParameterizedChannelCount: protectedChannels.count,
  protectedNonParameterizedChannelHash: protectedChannels.hash,
  databasePatchPath: dbSqlPath,
  catalogHash: finalCatalog.catalogHash,
}, null, 2));
if (printProjectedIssues && projectedSnapshot.issues.length > 0) {
  console.log(JSON.stringify(projectedSnapshot.issues, null, 2));
}
