import crypto from "node:crypto";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";
import { isDeepStrictEqual } from "node:util";

import { INSPIRATION_TYPES } from "./hotspot-inspiration-type-classifier.mjs";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const catalogPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json",
);
const sqlPaths = {
  platform: path.join(rootDir, "sql/inspiration/02_platform.sql"),
  hotlist: path.join(rootDir, "sql/inspiration/04_channel_hotlist.sql"),
  subscription: path.join(rootDir, "sql/inspiration/05_channel_subscription.sql"),
  template: path.join(rootDir, "sql/inspiration/06_channel_template.sql"),
};
const checkOnly = process.argv.includes("--check");
const snapshotFromDevDatabase = process.argv.includes("--snapshot-from-dev-db");
// 每条临时表 INSERT 最多包含 200 行，避免 IDE 对单条超大语句反复分析。
const SEED_INSERT_MAX_ROWS = 200;
// 每条 INSERT 的 UTF-8 文本目标上限为 256 KiB；超限单行独立成批。
const SEED_INSERT_MAX_BYTES = 256 * 1024;

const PLATFORM_COLUMNS = [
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

const CHANNEL_COLUMNS = [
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

function snapshotCatalog() {
  // 平台独立维护可见性。没有固定渠道的平台也要保留原 ID，供后台和后续接入使用。
  const platformColumns = PLATFORM_COLUMNS.map(([column]) => `p.${column}`).join(", ");
  const channelColumns = CHANNEL_COLUMNS.map(([column]) => (
    column === "f_meta_json" ? "c.f_meta_json - 'collectionRuntime' AS f_meta_json" : `c.${column}`
  )).join(", ");
  const { platforms, channels } = queryJson(`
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
  const previous = fs.existsSync(catalogPath) ? JSON.parse(fs.readFileSync(catalogPath, "utf8")) : {};
  const payload = {
    schemaVersion: "canonical-inspiration-channel-catalog-v1",
    platforms: stableRows(platforms, previous.platforms ?? []),
    channels: stableRows(channels, previous.channels ?? []),
  };
  validateCatalog(payload);
  return { ...payload, catalogHash: sha256(JSON.stringify(payload)) };
}

function loadCatalog() {
  if (!fs.existsSync(catalogPath)) {
    throw new Error(`Canonical channel catalog not found: ${catalogPath}`);
  }
  const catalog = JSON.parse(fs.readFileSync(catalogPath, "utf8"));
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
  // Availability, classification and repaired URLs are already materialized in the snapshot.
  validateCatalog(catalog);
  return catalog;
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

function sqlText(value) {
  return `'${String(value).replaceAll("'", "''")}'`;
}

function sqlValue(value, type) {
  if (value === null || value === undefined) return "NULL";
  if (type === "boolean") return value ? "true" : "false";
  if (type === "bigint" || type === "integer" || type.startsWith("numeric")) {
    return String(value);
  }
  if (type === "jsonb") return `${sqlText(JSON.stringify(value))}::jsonb`;
  return sqlText(value);
}

function seedInsertStatements(name, rows, columns) {
  // 保持普通 SQL 与现有 JDBC 脚本执行兼容，仅分割装载语句，不拆分外层事务。
  const prefix = `INSERT INTO ${name} VALUES\n`;
  const separator = ",\n";
  const separatorBytes = Buffer.byteLength(separator);
  const statementBytes = Buffer.byteLength(`${prefix};`);
  const statements = [];
  let batch = [];
  let batchBytes = statementBytes;

  for (const row of rows) {
    const rowSql = `    (${columns.map(([column, type]) => sqlValue(row[column], type)).join(", ")})`;
    const rowBytes = Buffer.byteLength(rowSql);
    if (batch.length > 0
        && (batch.length >= SEED_INSERT_MAX_ROWS
          || batchBytes + separatorBytes + rowBytes > SEED_INSERT_MAX_BYTES)) {
      statements.push(`${prefix}${batch.join(separator)};`);
      batch = [];
      batchBytes = statementBytes;
    }
    batchBytes += rowBytes + (batch.length > 0 ? separatorBytes : 0);
    batch.push(rowSql);
  }
  if (batch.length > 0) statements.push(`${prefix}${batch.join(separator)};`);
  return statements.join("\n\n");
}

function tempTable(name, columns, rows) {
  return `CREATE TEMP TABLE ${name} (\n${columns.map(([column, type]) => (
    `    ${column} ${type}`
  )).join(",\n")}\n) ON COMMIT DROP;\n\n${seedInsertStatements(name, rows, columns)}`;
}

function buildPlatformSql(catalog) {
  const columns = PLATFORM_COLUMNS.map(([column]) => column);
  return `-- Pip Studio canonical inspiration platform projection.\n`
    + `-- Generated from the unified channel catalog; do not maintain platform membership separately.\n`
    + `-- Catalog SHA-256: ${catalog.catalogHash}\n`
    + `BEGIN;\n\n`
    + `${tempTable("tmp_canonical_platform_seed", PLATFORM_COLUMNS, catalog.platforms)}\n\n`
    + `DO $$\nBEGIN\n`
    + `    IF EXISTS (\n`
    + `        SELECT 1 FROM tb_inspiration_platform target\n`
    + `        JOIN tmp_canonical_platform_seed seed ON seed.f_platform_key = target.f_platform_key\n`
    + `        WHERE target.f_deleted = 0 AND target.f_id <> seed.f_id\n`
    + `    ) THEN\n`
    + `        RAISE EXCEPTION 'Canonical platform ID conflicts with an existing platform key';\n`
    + `    END IF;\nEND\n$$;\n\n`
    + `INSERT INTO tb_inspiration_platform (${columns.join(", ")})\n`
    + `SELECT ${columns.join(", ")} FROM tmp_canonical_platform_seed\n`
    + `ON CONFLICT (f_platform_key) WHERE f_deleted = 0 DO NOTHING;\n\n`
    + `COMMIT;\n`;
}

function channelGroup(channel) {
  if (channel.f_hotlist_enabled) return "hotlist";
  if (channel.f_subscription_enabled && channel.f_entry_type === "executable_channel") {
    return "subscription";
  }
  return "template";
}

function buildChannelSql(catalog, group) {
  const rows = catalog.channels.filter((channel) => channelGroup(channel) === group);
  const columns = CHANNEL_COLUMNS.map(([column]) => column);
  const labels = {
    hotlist: "hotlist channels, including dual-capability ranking RSS",
    subscription: "executable subscription-only RSS channels",
    template: "RSSHub and X subscription templates",
  };
  const tempName = `tmp_canonical_${group}_channel_seed`;
  return `-- Pip Studio canonical ${labels[group]}.\n`
    + `-- Generated from one unified channel catalog; every channel key belongs to exactly one shard.\n`
    + `-- Catalog SHA-256: ${catalog.catalogHash}\n`
    + `BEGIN;\n\n`
    + `${tempTable(tempName, CHANNEL_COLUMNS, rows)}\n\n`
    + `DO $$\nBEGIN\n`
    + `    IF EXISTS (\n`
    + `        SELECT 1 FROM tb_inspiration_channel target\n`
    + `        JOIN ${tempName} seed ON seed.f_channel_key = target.f_channel_key\n`
    + `        WHERE target.f_source_scope = 'system'\n`
    + `          AND target.f_deleted = 0\n`
    + `          AND target.f_id <> seed.f_id\n`
    + `    ) THEN\n`
    + `        RAISE EXCEPTION 'Canonical channel ID conflicts with an existing channel key';\n`
    + `    END IF;\nEND\n$$;\n\n`
    + `INSERT INTO tb_inspiration_channel (${columns.join(", ")})\n`
    + `SELECT ${columns.join(", ")} FROM ${tempName}\n`
    + `ON CONFLICT (f_channel_key) WHERE f_source_scope = 'system' AND f_deleted = 0\n`
    + `DO NOTHING;\n\n`
    + `COMMIT;\n`;
}

function generatedFiles(catalog) {
  return new Map([
    [sqlPaths.platform, buildPlatformSql(catalog)],
    [sqlPaths.hotlist, buildChannelSql(catalog, "hotlist")],
    [sqlPaths.subscription, buildChannelSql(catalog, "subscription")],
    [sqlPaths.template, buildChannelSql(catalog, "template")],
  ]);
}

if (snapshotFromDevDatabase) {
  if (checkOnly) throw new Error("--check cannot be combined with --snapshot-from-dev-db");
  const snapshot = snapshotCatalog();
  fs.writeFileSync(catalogPath, `${JSON.stringify(snapshot, null, 2)}\n`);
}

const catalog = loadCatalog();
const outputs = generatedFiles(catalog);
for (const [filePath, content] of outputs) {
  if (checkOnly) {
    if (!fs.existsSync(filePath) || fs.readFileSync(filePath, "utf8") !== content) {
      console.error(`Canonical SQL is stale: ${path.relative(rootDir, filePath)}`);
      process.exitCode = 1;
    }
  } else {
    fs.writeFileSync(filePath, content);
  }
}

const counts = Object.fromEntries(["hotlist", "subscription", "template"].map((group) => [
  group,
  catalog.channels.filter((channel) => channelGroup(channel) === group).length,
]));
console.log(JSON.stringify({
  checkOnly,
  snapshotFromDevDatabase,
  catalogHash: catalog.catalogHash,
  platformCount: catalog.platforms.length,
  channelCount: catalog.channels.length,
  channelGroups: counts,
}, null, 2));
