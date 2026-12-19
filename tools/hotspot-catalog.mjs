import crypto from "node:crypto";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { isDeepStrictEqual } from "node:util";

import { INSPIRATION_TYPES } from "./hotspot-inspiration-type-classifier.mjs";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
export const sqlPaths = {
  platform: path.join(rootDir, "sql/inspiration/02_platform.sql"),
  logo: path.join(rootDir, "sql/inspiration/03_platform_logo.sql"),
  hotlist: path.join(rootDir, "sql/inspiration/04_channel_hotlist.sql"),
  subscription: path.join(rootDir, "sql/inspiration/05_channel_subscription.sql"),
  template: path.join(rootDir, "sql/inspiration/06_channel_template.sql"),
};

export const PLATFORM_COLUMNS = [
  ["f_id", "bigint"],
  ["f_platform_key", "varchar(128)"],
  ["f_platform_name", "varchar(255)"],
  ["f_platform_type", "varchar(32)"],
  ["f_access_region", "varchar(16)"],
  ["f_nsfw", "boolean"],
  ["f_catalog_visible", "boolean"],
  ["f_home_url", "text"],
  ["f_alias_json", "jsonb"],
  ["f_heat_weight", "numeric(8, 4)"],
  ["f_sort_weight", "integer"],
  ["f_meta_json", "jsonb"],
];

export const CHANNEL_COLUMNS = [
  ["f_id", "bigint"],
  ["f_source_scope", "varchar(16)"],
  ["f_platform_id", "bigint"],
  ["f_channel_key", "varchar(128)"],
  ["f_channel_name", "varchar(255)"],
  ["f_channel_description", "text"],
  ["f_icon_source_url", "text"],
  ["f_icon_storage_key", "text"],
  ["f_source_kind", "varchar(32)"],
  ["f_hotlist_enabled", "boolean"],
  ["f_subscription_enabled", "boolean"],
  ["f_recommended_inspiration_type", "varchar(32)"],
  ["f_entry_type", "varchar(32)"],
  ["f_is_primary_hotlist", "boolean"],
  ["f_template_channel_id", "bigint"],
  ["f_template_version", "varchar(32)"],
  ["f_instance_parameter_hash", "varchar(64)"],
  ["f_region_override", "varchar(32)"],
  ["f_language_override", "varchar(32)"],
  ["f_timezone_override", "varchar(64)"],
  ["f_hotlist_catalog_visible", "boolean"],
  ["f_subscription_catalog_visible", "boolean"],
  ["f_followable", "boolean"],
  ["f_collect_policy", "varchar(32)"],
  ["f_collect_mode", "varchar(32)"],
  ["f_adapter_code", "varchar(128)"],
  ["f_auth_mode", "varchar(32)"],
  ["f_source_url", "text"],
  ["f_source_url_hash", "varchar(64)"],
  ["f_home_url", "text"],
  ["f_template_schema_json", "jsonb"],
  ["f_config_schema_version", "varchar(64)"],
  ["f_config_status", "varchar(32)"],
  ["f_config_hash", "varchar(64)"],
  ["f_config_json", "jsonb"],
  ["f_credential_profile_key", "varchar(128)"],
  ["f_refresh_interval_seconds", "integer"],
  ["f_priority", "integer"],
  ["f_lifecycle_status", "varchar(32)"],
  ["f_compliance_status", "varchar(32)"],
  ["f_compliance_json", "jsonb"],
  ["f_manual_required", "boolean"],
  ["f_manual_required_reason", "varchar(255)"],
  ["f_heat_weight", "numeric(8, 4)"],
  ["f_sort_weight", "integer"],
  ["f_meta_json", "jsonb"],
];

function sha256(value) {
  return crypto.createHash("sha256").update(value).digest("hex");
}

function queryJson(sql) {
  const output = execFileSync(
    "docker",
    [
      "exec",
      "-e",
      "PGOPTIONS=-c default_transaction_read_only=on",
      "pip-studio-postgres",
      "psql",
      "-U",
      "pip_studio",
      "-d",
      "pip_studio",
      "-XqAt",
      "-v",
      "ON_ERROR_STOP=1",
      "-c",
      sql,
    ],
    { encoding: "utf8", maxBuffer: 256 * 1024 * 1024 },
  ).trim();
  return JSON.parse(output || "[]");
}

// PostgreSQL 的排序规则和 jsonb 键序可能与文件不同。只保留相同内容的排版，成员仍由查询决定。
function stableRows(rows, previous) {
  const byId = new Map(rows.map(row => [row.f_id, row]));
  const ordered = [];
  for (const old of previous) {
    const current = byId.get(old.f_id);
    if (!current) continue;
    byId.delete(old.f_id);
    ordered.push(isDeepStrictEqual(current, old) ? old : current);
  }
  return ordered.concat([...byId.values()]);
}

function databaseCatalog() {
  // 平台独立维护可见性。没有固定渠道的平台也要保留原 ID，供后台和后续接入使用。
  const platformColumns = PLATFORM_COLUMNS.map(([column]) => `p.${column}`).join(", ");
  const channelColumns = CHANNEL_COLUMNS.map(([column]) => (
    column === "f_meta_json" ? "c.f_meta_json - 'collectionRuntime' AS f_meta_json" : `c.${column}`
  )).join(", ");
  return queryJson(`
    WITH seed_channels AS (
      SELECT ${channelColumns}
      FROM tb_inspiration_channel c
      WHERE c.f_deleted = 0 AND c.f_source_scope = 'system'
        AND c.f_workspace_id IS NULL AND c.f_creator_user_id IS NULL
        AND COALESCE(c.f_meta_json ->> 'templateInstance', 'false') <> 'true'
    )
    SELECT json_build_object(
      'platforms', (
        SELECT json_agg(to_jsonb(seed) ORDER BY seed.f_platform_key)
        FROM (
          SELECT ${platformColumns}, p.f_logo_source_url
          FROM tb_inspiration_platform p
          WHERE p.f_deleted = 0
        ) seed
      ),
      'channels', (
        SELECT json_agg(to_jsonb(seed) ORDER BY seed.f_channel_key)
        FROM seed_channels seed
      )
    )::text
  `);
}

function validateCatalog(catalog) {
  if (!catalog.platforms?.length || !catalog.channels?.length) {
    throw new Error("Empty inspiration catalog");
  }
  const platformIds = new Set();
  const platformKeys = new Set();
  for (const platform of catalog.platforms) {
    if (platformIds.has(platform.f_id) || platformKeys.has(platform.f_platform_key)) {
      throw new Error(`Duplicate platform seed: ${platform.f_platform_key}`);
    }
    platformIds.add(platform.f_id);
    platformKeys.add(platform.f_platform_key);
  }
  const channelIds = new Set();
  const routes = new Set();
  const channelKeys = new Set();
  const executableSubscriptionSourceHashes = new Map();
  const templateInstances = new Map();
  for (const channel of catalog.channels) {
    const config = channel.f_config_json;
    const executable = channel.f_entry_type === "executable_channel";
    const fx = channel.f_platform_id === 1102337722156660 && config?.providerType === "fxtwitter"
      && channel.f_channel_key.startsWith("fxtwitter-") && !executable
      && /^https:\/\/(?:api\.)?fxtwitter\.com\//.test(config.feedUrlTemplate);
    const route = fx ? config.feedUrlTemplate : config?.route;
    const key = channel.f_entry_type + ":" + route;
    if (channel.f_collect_mode !== "rss" || channel.f_source_kind !== "rss"
        || channel.f_channel_key.startsWith("direct-")
        || channel.f_adapter_code !== "generic_rss" || (!fx && config?.providerType !== "rsshub")
        || !["route_template", "account_template", "executable_channel"].includes(channel.f_entry_type)
        || typeof route !== "string" || (!fx && !/^\/[\w.-]+(?:[/?]|$)/.test(route))
        || (executable && /[{}#\s]|\/:\w/.test(route))
        || Boolean(config.requiresInstantiation) === executable
        || (!fx && "feedUrlTemplate" in config)
        || ["runtimeProviderType", "feedUrl", "providerBaseUrl", "bridgeBaseUrl"].some(field => field in config)
        || (channel.f_source_url && channel.f_source_url !== "rsshub:/" + route)
        || routes.has(key)) {
      throw new Error("Invalid or duplicate RSSHub route: " + channel.f_channel_key);
    }
    routes.add(key);
    if (channel.f_source_scope !== "system" || channel.f_meta_json?.templateInstance
        || channel.f_meta_json?.workspacePrivate || channel.f_meta_json?.collectionRuntime) {
      throw new Error("Runtime channel data cannot be seeded");
    }
    if (channel.f_hotlist_enabled && channel.f_collect_policy === "on_follow") {
      throw new Error(`Hotlist cannot require a follow: ${channel.f_channel_key}`);
    }
    if (channelIds.has(channel.f_id) || channelKeys.has(channel.f_channel_key)) {
      throw new Error(`Duplicate channel seed: ${channel.f_channel_key}`);
    }
    if (!platformIds.has(channel.f_platform_id)) {
      throw new Error(`Channel platform missing: ${channel.f_channel_key}`);
    }
    if (!channel.f_hotlist_enabled && !channel.f_subscription_enabled) {
      const catalogOnly = channel.f_meta_json?.catalogOnly === true;
      if (!catalogOnly
          || channel.f_followable
          || channel.f_hotlist_catalog_visible
          || channel.f_subscription_catalog_visible
          || channel.f_collect_policy !== "manual"
          || !["active", "paused", "restricted", "disabled"].includes(channel.f_lifecycle_status)) {
        throw new Error(`Invalid catalog-only channel: ${channel.f_channel_key}`);
      }
    }
    if (!INSPIRATION_TYPES.has(channel.f_recommended_inspiration_type)) {
      throw new Error(`Channel inspiration type invalid: ${channel.f_channel_key}`);
    }
    if (channel.f_source_scope === "system"
        && channel.f_source_kind === "rss"
        && channel.f_subscription_enabled
        && channel.f_entry_type === "executable_channel"
        && channel.f_source_url_hash) {
      const existingChannelKey = executableSubscriptionSourceHashes.get(
        channel.f_source_url_hash,
      );
      if (existingChannelKey) {
        throw new Error(
          `Duplicate executable subscription source: ${existingChannelKey}, ${channel.f_channel_key}`,
        );
      }
      executableSubscriptionSourceHashes.set(
        channel.f_source_url_hash,
        channel.f_channel_key,
      );
    }
    if (channel.f_template_channel_id != null && channel.f_instance_parameter_hash) {
      const templateInstanceKey = [
        channel.f_template_channel_id,
        channel.f_template_version,
        channel.f_instance_parameter_hash,
      ].join(":");
      const existingChannelKey = templateInstances.get(templateInstanceKey);
      if (existingChannelKey) {
        throw new Error(
          `Duplicate template channel instance: ${existingChannelKey}, ${channel.f_channel_key}`,
        );
      }
      templateInstances.set(templateInstanceKey, channel.f_channel_key);
    }
    channelIds.add(channel.f_id);
    channelKeys.add(channel.f_channel_key);
  }
  for (const channel of catalog.channels) {
    if (channel.f_template_channel_id != null
        && !channelIds.has(channel.f_template_channel_id)) {
      throw new Error(`Template channel missing: ${channel.f_channel_key}`);
    }
  }
}

export function channelGroup(channel) {
  if (channel.f_hotlist_enabled) return "hotlist";
  if (channel.f_subscription_enabled && channel.f_entry_type === "executable_channel") {
    return "subscription";
  }
  return "template";
}

// 只读回生成器写出的 VALUES 字面量。文本可能含单引号、逗号、括号或换行。
function seedRows(file, table, columns) {
  if (!fs.existsSync(file)) return [];
  const sql = fs.readFileSync(file, "utf8");
  const prefix = `\nINSERT INTO ${table} VALUES\n`;
  const literal = /(?:'((?:[^']|'')*)'(?:::jsonb)?|NULL|true|false|-?\d+(?:\.\d+)?(?:e[+-]?\d+)?)/y;
  const rows = [];
  let offset = 0;
  while ((offset = sql.indexOf(prefix, offset)) !== -1) {
    offset += prefix.length;
    do {
      const row = {};
      consume("    (");
      for (const [index, [key, type]] of columns.entries()) {
        if (index) consume(", ");
        literal.lastIndex = offset;
        const match = literal.exec(sql);
        if (!match) throw new Error(`Invalid seed literal in ${file} at ${offset}`);
        offset = literal.lastIndex;
        const text = match[1]?.replaceAll("''", "'");
        if (match[0] === "NULL") row[key] = null;
        else if (type === "jsonb") row[key] = JSON.parse(text);
        else if (text !== undefined) row[key] = text;
        else row[key] = JSON.parse(match[0]);
      }
      consume(")");
      rows.push(row);
      if (sql[offset] === ";") break;
      consume(",\n");
    } while (true);
  }
  return rows;

  function consume(token) {
    if (!sql.startsWith(token, offset)) throw new Error(`Invalid seed format in ${file} at ${offset}`);
    offset += token.length;
  }
}

const groups = ["hotlist", "subscription", "template"];
const logoColumns = [["f_platform_key", "text"], ["f_logo_source_url", "text"]];

function seedCatalog(fromDatabase) {
  const platforms = seedRows(sqlPaths.platform, "tmp_canonical_platform_seed", PLATFORM_COLUMNS);
  const logos = seedRows(sqlPaths.logo, "tmp_platform_logo_catalog_seed", logoColumns);
  const byKey = new Map(logos.map(row => [row.f_platform_key, row.f_logo_source_url]));
  const duplicateLogo = byKey.size !== logos.length;
  for (const platform of platforms) {
    platform.f_logo_source_url = byKey.get(platform.f_platform_key) ?? null;
    byKey.delete(platform.f_platform_key);
  }
  // 两次导出之间，03 仍可能包含刚从 02 移除的平台。
  if (!fromDatabase && (byKey.size || duplicateLogo)) {
    throw new Error("Missing or duplicate platform for seed logo");
  }
  const channels = groups.flatMap(group => seedRows(
    sqlPaths[group], `tmp_canonical_${group}_channel_seed`, CHANNEL_COLUMNS,
  ));
  return { platforms, channels };
}

// 摘要按 SQL 列顺序和分片顺序计算，不依赖数据库返回的对象键序。
function catalogHash({ platforms, channels }) {
  const platformKeys = [...PLATFORM_COLUMNS.map(([key]) => key), "f_logo_source_url"];
  return sha256(JSON.stringify([
    platforms.map(row => platformKeys.map(key => row[key])),
    ...groups.map(group => channels.filter(row => channelGroup(row) === group)
      .map(row => CHANNEL_COLUMNS.map(([key]) => row[key]))),
  ]));
}

export function loadCatalog(fromDatabase = false) {
  const previous = seedCatalog(fromDatabase);
  let catalog = previous;
  if (fromDatabase) {
    const current = databaseCatalog();
    validateCatalog(current);
    catalog = {
      platforms: stableRows(current.platforms, previous.platforms),
      channels: stableRows(current.channels, previous.channels),
    };
  } else {
    validateCatalog(catalog);
  }
  catalog.catalogHash = catalogHash(catalog);
  if (!fromDatabase) {
    for (const name of ["platform", ...groups]) {
      const header = fs.readFileSync(sqlPaths[name], "utf8").split("\n", 3)[2];
      if (header !== `-- Catalog SHA-256: ${catalog.catalogHash}`) {
        throw new Error(`Catalog checksum mismatch in ${sqlPaths[name]}`);
      }
    }
  }
  return catalog;
}
