import crypto from "node:crypto";
import { execFileSync } from "node:child_process";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

import {
  INSPIRATION_TYPES,
  classifyRecommendedInspirationType,
} from "./hotspot-inspiration-type-classifier.mjs";
import { applyChannelAvailabilityOverrides } from "./hotspot-channel-availability-overrides.mjs";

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

const PLATFORM_COLUMNS = [
  ["f_id", "bigint"],
  ["f_platform_key", "varchar(128)"],
  ["f_platform_name", "varchar(255)"],
  ["f_platform_type", "varchar(32)"],
  ["f_default_region", "varchar(32)"],
  ["f_default_language", "varchar(32)"],
  ["f_default_timezone", "varchar(64)"],
  ["f_home_url", "text"],
  ["f_alias_json", "jsonb"],
  ["f_lifecycle_status", "varchar(32)"],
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

const BUILD_PROVENANCE_KEYS = new Set([
  "referenceProject",
  "referenceProjects",
  "dailyHotRoutes",
  "newsNowCoverage",
  "foloCoverage",
  "dailyHotCoverage",
  "providerManaged",
  "suggestedAction",
  "validationStatus",
  "validatedAt",
  "validationReasonCode",
  "validationEnvironment",
  "validationInventoryKey",
  "validationInventoryKeys",
  "inventoryKey",
  "inventoryKeys",
  "sourceCandidates",
  "originalChannelKey",
  "foldedInstanceCount",
  "mergedInventoryCount",
  "capabilityNormalization",
  "channelKind",
  "directoryType",
  "workbookHash",
  "workbookSheet",
  "workbookRowNumber",
  "workbookLifecycle",
  "generatedCatalog",
  "foloCatalog",
  "foloUrl",
  "foloFeedIds",
  "generatedFoloChannelCatalog",
  "generatedFoloRsshubCatalog",
  "rsshubMetadata",
  "hotlistCapability",
  "sourceKeys",
  "catalogType",
  "matchedRoute",
  "concreteRoute",
  "replacementFor",
  "snapshotVersion",
  "normalizedRouteTemplate",
  "optionalProviderConfigKeys",
  "requiredProviderConfigKeys",
  "routeCount",
  "rssChannelCount",
  "hotlistChannelCount",
  "inventoryChannelCount",
  "sourcePlatformKeys",
  "sourceCategoryKeys",
  "categoryNames",
  "categoryWeights",
  "heatWeightBootstrapSource",
  "heatWeightBootstrapVersion",
  "heatCredibilitySource",
  "runtimeImplementation",
  "canonicalSourceUrl",
  "mergedInventoryEvidence",
  "runtimeEvidence",
  "dataLevel",
  "sourceStatus",
  "sourceValidationStatus",
  "diagnosticLabels",
]);

function sha256(value) {
  return crypto.createHash("sha256").update(value).digest("hex");
}

function cleanBuildProvenance(value) {
  if (Array.isArray(value)) return value.map(cleanBuildProvenance);
  if (value === null || typeof value !== "object") return value;
  return Object.fromEntries(
    Object.entries(value)
      .filter(([key]) => !BUILD_PROVENANCE_KEYS.has(key))
      .map(([key, child]) => [key, cleanBuildProvenance(child)]),
  );
}

function canonicalChannelKey(value) {
  return String(value ?? "")
    .replace(/^folo-rsshub-/u, "rsshub-")
    .replace(/^folo-direct-/u, "direct-")
    .replace(/^folo-feed-/u, "direct-");
}

function text(value) {
  return String(value ?? "").trim();
}

function values(value) {
  return Array.isArray(value) ? value.map(text).filter(Boolean) : [];
}

function resolvedRoute(value) {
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
  return route;
}

function containsRoutePlaceholder(value) {
  const route = resolvedRoute(value);
  return route.includes("*")
    || /:[A-Za-z][A-Za-z0-9_-]*(?:[{][^}]*[}])?(?:[?])?/u.test(route)
    || /[{][^}]+[}]/u.test(route)
    || /[$][{][^}]+[}]/u.test(route);
}

function requiredProviderConfigKeys(compliance) {
  return [...new Set([
    ...values(compliance?.requiredConfigKeys),
    ...values(compliance?.runtimeRequirements?.requiredConfigKeys),
  ])].sort();
}

function channelProviderType(channel) {
  return text(channel?.f_config_json?.providerType).toLowerCase();
}

function isTwitterEmbeddedTimeline(channel) {
  const config = channel?.f_config_json || {};
  return channelProviderType(channel) === "rsshub"
    && text(config.route).startsWith("/twitter/user/")
    && config.requiresInstantiation !== true;
}

function normalizeTwitterEmbeddedTimelineRequirements(compliance) {
  const normalized = { ...(compliance || {}) };
  const moveRequiredToOptional = (target) => {
    if (!target || typeof target !== "object") return;
    const required = values(target.requiredConfigKeys);
    if (required.length === 0) return;
    target.requiredConfigKeys = [];
    target.optionalConfigKeys = [...new Set([
      ...values(target.optionalConfigKeys),
      ...required,
    ])].sort();
  };
  moveRequiredToOptional(normalized);
  if (normalized.runtimeRequirements && typeof normalized.runtimeRequirements === "object") {
    normalized.runtimeRequirements = { ...normalized.runtimeRequirements };
    moveRequiredToOptional(normalized.runtimeRequirements);
  }
  const validationStatus = text(normalized.validationStatus).toUpperCase();
  if (!validationStatus || validationStatus.startsWith("PASS")) {
    normalized.reasonCode = "rsshub_public_timeline_fallback";
  }
  return normalized;
}

function providerReadinessReason(channel, requiredConfigKeys) {
  if (channelProviderType(channel) === "rss-bridge") return "rss_bridge_provider_not_provisioned";
  if (requiredConfigKeys.length > 0) return "rsshub_provider_configuration_required";
  return "";
}

function normalizeChannelAvailability(channel) {
  const normalized = {
    ...channel,
    f_config_json: { ...(channel.f_config_json || {}) },
    f_compliance_json: { ...(channel.f_compliance_json || {}) },
    f_template_schema_json: { ...(channel.f_template_schema_json || {}) },
  };
  const route = text(normalized.f_config_json.route || normalized.f_config_json.routeTemplate);
  const hasRoutePlaceholder = channelProviderType(normalized) === "rsshub"
    && containsRoutePlaceholder(route);
  const invalidConcreteRoute = normalized.f_entry_type === "executable_channel"
    && channelProviderType(normalized) === "rsshub"
    && hasRoutePlaceholder;

  if (normalized.f_hotlist_enabled && normalized.f_collect_policy === "on_follow") {
    normalized.f_collect_policy = "always";
  }

  // RSSHub top-feed snapshots occasionally contain unresolved route tokens. The matching
  // route template remains in the catalog, so do not materialize a second invalid channel.
  if (invalidConcreteRoute && text(normalized.f_channel_key).startsWith("rsshub-top-")) {
    return null;
  }
  if (hasRoutePlaceholder) {
    normalized.f_followable = false;
    normalized.f_collect_policy = "manual";
    normalized.f_lifecycle_status = "paused";
    if (invalidConcreteRoute) {
      normalized.f_entry_type = "route_template";
      normalized.f_config_json.requiresInstantiation = true;
    }
  }

  if (isTwitterEmbeddedTimeline(normalized)) {
    normalized.f_compliance_json = normalizeTwitterEmbeddedTimelineRequirements(
      normalized.f_compliance_json,
    );
  }
  const requiredConfigKeys = requiredProviderConfigKeys(normalized.f_compliance_json);
  const readinessReason = providerReadinessReason(normalized, requiredConfigKeys);
  if (normalized.f_entry_type === "executable_channel" && readinessReason) {
    normalized.f_followable = false;
    normalized.f_collect_policy = "manual";
    normalized.f_lifecycle_status = "paused";
    normalized.f_manual_required = true;
    normalized.f_manual_required_reason = readinessReason;
    normalized.f_compliance_json = {
      ...normalized.f_compliance_json,
      validationStatus: "REQUIRES_SERVER_CONFIGURATION",
      reasonCode: readinessReason,
      providerType: channelProviderType(normalized),
      requiredConfigKeys,
    };
  }
  return normalized;
}

function enrichCatalog(catalog) {
  const platformsById = new Map(
    catalog.platforms.map((platform) => [String(platform.f_id), platform]),
  );
  const channels = catalog.channels
    .map(normalizeChannelAvailability)
    .filter(Boolean);
  const payload = {
    schemaVersion: catalog.schemaVersion,
    platforms: catalog.platforms,
    channels: channels.map((channel) => ({
      ...channel,
      f_recommended_inspiration_type: classifyRecommendedInspirationType(
        channel,
        platformsById.get(String(channel.f_platform_id)),
      ).type,
    })),
  };
  return { ...payload, catalogHash: sha256(JSON.stringify(payload)) };
}

function cleanReferenceCopy(value) {
  return String(value ?? "")
    .replace(/\bFolo\b/giu, "")
    .replace(/\bDailyHotApi\b/giu, "")
    .replace(/\bNewsNow\b/giu, "")
    .replace(/\s{2,}/gu, " ")
    .replace(/\s+([，。；：、])/gu, "$1")
    .trim();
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
      "-At",
      "-v",
      "ON_ERROR_STOP=1",
      "-c",
      sql,
    ],
    { encoding: "utf8", maxBuffer: 256 * 1024 * 1024 },
  ).trim();
  return JSON.parse(output || "[]");
}

function snapshotCatalog() {
  const capabilityCondition = "c.f_deleted = 0 AND c.f_source_scope = 'system' "
    + "AND (c.f_hotlist_enabled = true OR c.f_subscription_enabled = true "
    + "OR COALESCE(c.f_meta_json ->> 'catalogOnly', 'false') = 'true')";
  const platformColumns = PLATFORM_COLUMNS.map(([column]) => `p.${column}`).join(", ");
  const channelColumns = CHANNEL_COLUMNS.map(([column]) => `c.${column}`).join(", ");
  const platforms = queryJson(`
    SELECT COALESCE(jsonb_agg(to_jsonb(seed) ORDER BY seed.f_platform_key), '[]'::jsonb)::text
    FROM (
      SELECT ${platformColumns}
      FROM tb_inspiration_platform p
      WHERE p.f_deleted = 0
        AND EXISTS (
          SELECT 1
          FROM tb_inspiration_channel c
          WHERE c.f_platform_id = p.f_id
            AND ${capabilityCondition}
        )
    ) seed
  `).map((row) => ({ ...row, f_meta_json: cleanBuildProvenance(row.f_meta_json) }));
  const channels = queryJson(`
    SELECT COALESCE(jsonb_agg(to_jsonb(seed) ORDER BY seed.f_channel_key), '[]'::jsonb)::text
    FROM (
      SELECT ${channelColumns}
      FROM tb_inspiration_channel c
      WHERE ${capabilityCondition}
    ) seed
  `).map((row) => {
    const duplicateUpsertFailure = String(row.f_manual_required_reason || "")
      .includes("ON CONFLICT DO UPDATE command cannot affect row a second time");
    return {
      ...row,
      f_channel_key: canonicalChannelKey(row.f_channel_key),
      f_channel_name: cleanReferenceCopy(row.f_channel_name),
      f_channel_description: cleanReferenceCopy(row.f_channel_description),
      f_lifecycle_status: duplicateUpsertFailure ? "active" : row.f_lifecycle_status,
      f_manual_required: duplicateUpsertFailure ? false : row.f_manual_required,
      f_manual_required_reason: duplicateUpsertFailure ? "none" : row.f_manual_required_reason,
      f_template_schema_json: cleanBuildProvenance(row.f_template_schema_json),
      f_config_json: cleanBuildProvenance(row.f_config_json),
      f_compliance_json: cleanBuildProvenance(row.f_compliance_json),
      f_meta_json: cleanBuildProvenance(row.f_meta_json),
    };
  });
  const payload = {
    schemaVersion: "canonical-inspiration-channel-catalog-v1",
    platforms,
    channels,
  };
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
  const enrichedCatalog = enrichCatalog(applyChannelAvailabilityOverrides(catalog));
  validateCatalog(enrichedCatalog);
  return enrichedCatalog;
}

function validateCatalog(catalog) {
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
  const channelKeys = new Set();
  const executableSubscriptionSourceHashes = new Map();
  const templateInstances = new Map();
  for (const channel of catalog.channels) {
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
          || channel.f_subscription_catalog_visible
          || channel.f_collect_policy !== "manual"
          || !["paused", "restricted", "disabled"].includes(channel.f_lifecycle_status)) {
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

function seedRows(rows, columns) {
  return rows.map((row) => (
    `    (${columns.map(([column, type]) => sqlValue(row[column], type)).join(", ")})`
  )).join(",\n");
}

function tempTable(name, columns, rows) {
  return `CREATE TEMP TABLE ${name} (\n${columns.map(([column, type]) => (
    `    ${column} ${type}`
  )).join(",\n")}\n) ON COMMIT DROP;\n\nINSERT INTO ${name} VALUES\n${seedRows(rows, columns)};`;
}

function buildPlatformSql(catalog) {
  const columns = PLATFORM_COLUMNS.map(([column]) => column);
  const updateColumns = columns.filter((column) => !["f_id", "f_platform_key"].includes(column));
  return `-- Pip Studio canonical inspiration platform projection.\n`
    + `-- Generated from the unified channel catalog; do not maintain platform membership separately.\n`
    + `-- Catalog SHA-256: ${catalog.catalogHash}\n`
    + `BEGIN;\n\n`
    + `-- Remove identifiers from the former build-time reference compiler before re-seeding canonical keys.\n`
    + `DELETE FROM tb_inspiration_channel\n`
    + `WHERE f_source_scope = 'system'\n`
    + `  AND f_deleted = 0\n`
    + `  AND (LOWER(f_channel_key) LIKE 'folo-%'\n`
    + `       OR LOWER(f_channel_key) LIKE 'dailyhot-%'\n`
    + `       OR LOWER(f_channel_key) LIKE 'newsnow-%');\n\n`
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
    + `ON CONFLICT (f_platform_key) WHERE f_deleted = 0 DO UPDATE SET\n`
    + `${updateColumns.map((column) => `    ${column} = EXCLUDED.${column}`).join(",\n")},\n`
    + `    f_update_time = CURRENT_TIMESTAMP;\n\n`
    + `DELETE FROM tb_inspiration_platform target\n`
    + `WHERE target.f_deleted = 0\n`
    + `  AND NOT EXISTS (\n`
    + `      SELECT 1 FROM tmp_canonical_platform_seed seed\n`
    + `      WHERE seed.f_platform_key = target.f_platform_key\n`
    + `  )\n`
    + `  AND NOT EXISTS (\n`
    + `      SELECT 1 FROM tb_inspiration_channel channel\n`
    + `      WHERE channel.f_platform_id = target.f_id\n`
    + `        AND channel.f_source_scope = 'workspace'\n`
    + `        AND channel.f_deleted = 0\n`
    + `  );\n\nCOMMIT;\n`;
}

function channelGroup(channel) {
  if (channel.f_hotlist_enabled) return "hotlist";
  if (channel.f_subscription_enabled && channel.f_entry_type === "executable_channel") {
    return "subscription";
  }
  return "template";
}

function groupCleanup(group) {
  if (group === "subscription") {
    return "target.f_hotlist_enabled = false\n"
      + "  AND target.f_subscription_enabled = true\n"
      + "  AND target.f_entry_type = 'executable_channel'";
  }
  return "target.f_hotlist_enabled = false\n"
    + "  AND (target.f_subscription_enabled = false\n"
    + "       OR target.f_entry_type <> 'executable_channel')";
}

function buildChannelCleanupSql(group, tempName) {
  if (group === "hotlist") return "";
  return `DELETE FROM tb_inspiration_channel target\n`
    + `WHERE target.f_source_scope = 'system'\n`
    + `  AND target.f_deleted = 0\n`
    + `  AND ${groupCleanup(group)}\n`
    + `  AND NOT EXISTS (\n`
    + `      SELECT 1 FROM ${tempName} seed\n`
    + `      WHERE seed.f_channel_key = target.f_channel_key\n`
    + `  );\n\n`;
}

function buildChannelStateNormalizationSql(group) {
  if (group !== "hotlist") return "";
  return `UPDATE tb_inspiration_channel target\n`
    + `SET f_manual_required_time = NULL,\n`
    + `    f_update_time = CURRENT_TIMESTAMP\n`
    + `WHERE target.f_hotlist_enabled = true\n`
    + `  AND target.f_deleted = 0\n`
    + `  AND target.f_manual_required = false\n`
    + `  AND target.f_manual_required_time IS NOT NULL;\n\n`;
}

function buildChannelSql(catalog, group) {
  const rows = catalog.channels.filter((channel) => channelGroup(channel) === group);
  const columns = CHANNEL_COLUMNS.map(([column]) => column);
  const immutableColumns = new Set(["f_id", "f_source_scope", "f_channel_key"]);
  const updateColumns = columns.filter((column) => !immutableColumns.has(column));
  const labels = {
    hotlist: "hotlist channels, including dual-capability ranking RSS",
    subscription: "executable subscription-only RSS channels",
    template: "RSS route, bridge, account templates, and catalog-only channels",
  };
  const tempName = `tmp_canonical_${group}_channel_seed`;
  const cleanupSql = buildChannelCleanupSql(group, tempName);
  const stateNormalizationSql = buildChannelStateNormalizationSql(group);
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
    + `DO UPDATE SET\n`
    + `${updateColumns.map((column) => `    ${column} = EXCLUDED.${column}`).join(",\n")},\n`
    + `    f_update_time = CURRENT_TIMESTAMP;\n\n`
    + stateNormalizationSql
    + cleanupSql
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
