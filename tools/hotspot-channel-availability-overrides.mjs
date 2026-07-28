import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");

export const availabilityOverridesPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/verification/channel-availability-overrides.json",
);

const SUPPORTED_LIFECYCLE_STATUSES = new Set([
  "active",
  "paused",
  "restricted",
  "disabled",
]);
const MAX_CONFIGURED_RESPONSE_BYTES = 32 * 1024 * 1024;
const ALLOWED_PUBLIC_HEADER_NAMES = new Set([
  "user-agent", "referer", "origin", "accept-language", "accept",
]);

function text(value) {
  return String(value ?? "").trim();
}

function sha256(value) {
  return crypto.createHash("sha256").update(value).digest("hex");
}

function readOverrides(filePath) {
  if (!fs.existsSync(filePath)) {
    return {
      schemaVersion: "hotspot-channel-availability-overrides-v1",
      sourceRepairs: {},
      validatedRecoveries: {},
      statusOverrides: {},
    };
  }
  const overrides = JSON.parse(fs.readFileSync(filePath, "utf8"));
  if (overrides.schemaVersion !== "hotspot-channel-availability-overrides-v1") {
    throw new Error(`Unsupported channel availability overrides: ${overrides.schemaVersion}`);
  }
  return {
    ...overrides,
    sourceRepairs: overrides.sourceRepairs || {},
    validatedRecoveries: overrides.validatedRecoveries || {},
    statusOverrides: overrides.statusOverrides || {},
  };
}

function validateEntry(channelKey, channel, entry, entryType) {
  if (!channel) throw new Error(`Availability override channel missing: ${channelKey}`);
  if (entry.channelId != null && String(entry.channelId) !== String(channel.f_id)) {
    throw new Error(`Availability override channel ID mismatch: ${channelKey}`);
  }
  if (entryType === "sourceRepair" && !text(entry.sourceUrl) && !text(entry.route)) {
    throw new Error(`Availability source repair is empty: ${channelKey}`);
  }
  if (entryType === "statusOverride"
      && !SUPPORTED_LIFECYCLE_STATUSES.has(text(entry.lifecycleStatus))) {
    throw new Error(`Availability lifecycle status is invalid: ${channelKey}`);
  }
  const maxResponseBytes = Number(entry.maxResponseBytes || 0);
  if (!Number.isInteger(maxResponseBytes)
      || maxResponseBytes < 0
      || maxResponseBytes > MAX_CONFIGURED_RESPONSE_BYTES) {
    throw new Error(`Availability response budget is invalid: ${channelKey}`);
  }
  if (entry.headers != null) {
    if (typeof entry.headers !== "object" || Array.isArray(entry.headers)) {
      throw new Error(`Availability request headers are invalid: ${channelKey}`);
    }
    for (const [name, value] of Object.entries(entry.headers)) {
      const normalizedName = text(name).toLowerCase();
      if ((!ALLOWED_PUBLIC_HEADER_NAMES.has(normalizedName) && !normalizedName.startsWith("x-"))
          || !text(value)) {
        throw new Error(`Availability request header is not allowed: ${channelKey}:${name}`);
      }
    }
  }
  if (entry.configJson != null
      && (typeof entry.configJson !== "object" || Array.isArray(entry.configJson))) {
    throw new Error(`Availability replacement config is invalid: ${channelKey}`);
  }
}

function applySourceUrlRepair(channel, repair) {
  const sourceUrl = text(repair.sourceUrl);
  const route = text(repair.route);
  const maxResponseBytes = Number(repair.maxResponseBytes || 0);
  const headers = Object.fromEntries(Object.entries(repair.headers || {})
    .map(([name, value]) => [text(name), text(value)])
    .filter(([name, value]) => name && value));
  const replacementConfig = repair.configJson && typeof repair.configJson === "object"
    ? repair.configJson
    : null;
  const config = {
    ...(replacementConfig || channel.f_config_json || {}),
    ...(!replacementConfig && sourceUrl ? { feedUrl: sourceUrl } : {}),
    ...(route ? { route } : {}),
    ...(repair.providerType ? { providerType: text(repair.providerType) } : {}),
    ...(maxResponseBytes > 0 ? { maxResponseBytes } : {}),
    ...(Object.keys(headers).length > 0 ? { headers } : {}),
  };
  const directProviderReplacement = text(repair.providerType) === "direct" && Boolean(sourceUrl);
  if (directProviderReplacement) {
    delete config.route;
    delete config.routeTemplate;
    delete config.rsshubCatalog;
    delete config.requiresInstantiation;
  }
  if (route && config.rsshubCatalog && typeof config.rsshubCatalog === "object") {
    config.rsshubCatalog = {
      ...config.rsshubCatalog,
      sourceUrl: `rsshub://${route.replace(/^\/+/, "")}`,
    };
  }
  const metadata = { ...(channel.f_meta_json || {}) };
  if (directProviderReplacement) {
    delete metadata.rsshubUrl;
    delete metadata.rsshubFeedId;
    delete metadata.generatedRsshubTopFeedCatalog;
  }
  return {
    ...channel,
    ...(sourceUrl ? {
      f_source_url: sourceUrl,
      f_source_url_hash: sha256(sourceUrl),
    } : {}),
    ...(route ? {
      f_instance_parameter_hash: sha256(route),
      f_meta_json: {
        ...metadata,
        rsshubUrl: `rsshub://${route.replace(/^\/+/, "")}`,
      },
    } : {}),
    ...(directProviderReplacement ? {
      f_meta_json: metadata,
      f_template_channel_id: null,
      f_template_version: "none",
      f_instance_parameter_hash: null,
    } : {}),
    ...(repair.channelName ? { f_channel_name: text(repair.channelName) } : {}),
    ...(repair.channelDescription
      ? { f_channel_description: text(repair.channelDescription) }
      : {}),
    ...(repair.homeUrl ? { f_home_url: text(repair.homeUrl) } : {}),
    ...(repair.sourceKind ? { f_source_kind: text(repair.sourceKind) } : {}),
    ...(repair.collectMode ? { f_collect_mode: text(repair.collectMode) } : {}),
    ...(repair.adapterCode ? { f_adapter_code: text(repair.adapterCode) } : {}),
    f_config_hash: sha256(JSON.stringify(config)),
    f_config_json: config,
    f_compliance_json: {
      ...(channel.f_compliance_json || {}),
      validationStatus: text(repair.validationStatus) || "PASS",
      reasonCode: text(repair.reasonCode) || "feed_url_repaired",
      validationEnvironment: text(repair.validationEnvironment) || "production-fetch-runtime-v1",
      validatedAt: text(repair.validatedAt),
      previousSourceUrl: text(repair.previousSourceUrl),
      ...(repair.providerType ? { providerType: text(repair.providerType) } : {}),
    },
  };
}

function applyValidatedRecovery(channel, recovery) {
  return {
    ...channel,
    f_followable: true,
    f_collect_policy: channel.f_hotlist_enabled ? "always" : "on_follow",
    f_lifecycle_status: "active",
    f_compliance_json: {
      ...(channel.f_compliance_json || {}),
      validationStatus: text(recovery.validationStatus) || "PASS",
      reasonCode: text(recovery.reasonCode) || "live_probe_recovered",
      validationEnvironment: text(recovery.validationEnvironment) || "production-fetch-runtime-v1",
      validatedAt: text(recovery.validatedAt),
      validationMessage: "",
    },
  };
}

function enforceHotlistCollectionPolicy(channel) {
  if (!channel.f_hotlist_enabled) {
    return channel;
  }
  const followOnlyDescriptions = new Set([
    "已收录的固定 RSSHub 频道，用户关注后按需采集。",
    "由 RSSHub 路由目录提供，用户订阅后按需采集。",
  ]);
  const normalizedDescription = followOnlyDescriptions.has(channel.f_channel_description)
    ? "由 RSSHub 路由目录提供的公开热榜，系统定时采集并支持用户订阅。"
    : channel.f_channel_description;
  const executableHotlist = channel.f_entry_type === "executable_channel"
    && channel.f_config_status === "ready"
    && channel.f_compliance_status === "allowed";
  const normalizedPolicy = "always";
  const normalizedLifecycleStatus = executableHotlist
    ? "active"
    : channel.f_lifecycle_status;
  const normalizedManualRequired = executableHotlist
    ? false
    : channel.f_manual_required;
  const normalizedManualRequiredReason = executableHotlist
    ? "none"
    : channel.f_manual_required_reason;
  if (normalizedDescription === channel.f_channel_description
      && normalizedPolicy === channel.f_collect_policy
      && normalizedLifecycleStatus === channel.f_lifecycle_status
      && normalizedManualRequired === channel.f_manual_required
      && normalizedManualRequiredReason === channel.f_manual_required_reason) {
    return channel;
  }
  return {
    ...channel,
    f_channel_description: normalizedDescription,
    f_collect_policy: normalizedPolicy,
    f_lifecycle_status: normalizedLifecycleStatus,
    f_manual_required: normalizedManualRequired,
    f_manual_required_reason: normalizedManualRequiredReason,
  };
}

function applyStatusOverride(channel, status) {
  return {
    ...channel,
    f_followable: false,
    f_collect_policy: "manual",
    f_lifecycle_status: text(status.lifecycleStatus),
    f_compliance_json: {
      ...(channel.f_compliance_json || {}),
      validationStatus: text(status.validationStatus),
      reasonCode: text(status.reasonCode),
      validationEnvironment: text(status.validationEnvironment) || "production-fetch-runtime-v1",
      validatedAt: text(status.validatedAt),
      validationMessage: text(status.message),
    },
  };
}

/**
 * 将真实抓取验证结论投影到统一渠道目录，不改变平台/渠道主数据归属。
 */
export function applyChannelAvailabilityOverrides(
  catalog,
  filePath = availabilityOverridesPath,
) {
  const overrides = readOverrides(filePath);
  const channelsByKey = new Map(catalog.channels.map((channel) => [
    text(channel.f_channel_key),
    channel,
  ]));

  for (const [channelKey, repair] of Object.entries(overrides.sourceRepairs)) {
    const channel = channelsByKey.get(channelKey);
    validateEntry(channelKey, channel, repair, "sourceRepair");
    channelsByKey.set(channelKey, applySourceUrlRepair(channel, repair));
  }
  for (const [channelKey, recovery] of Object.entries(overrides.validatedRecoveries)) {
    const channel = channelsByKey.get(channelKey);
    validateEntry(channelKey, channel, recovery, "validatedRecovery");
    channelsByKey.set(channelKey, applyValidatedRecovery(channel, recovery));
  }
  for (const [channelKey, status] of Object.entries(overrides.statusOverrides)) {
    const channel = channelsByKey.get(channelKey);
    validateEntry(channelKey, channel, status, "statusOverride");
    const repair = overrides.sourceRepairs[channelKey];
    const recovery = overrides.validatedRecoveries[channelKey];
    if (text(repair?.validationStatus).startsWith("PASS")
        || text(recovery?.validationStatus).startsWith("PASS")) continue;
    channelsByKey.set(channelKey, applyStatusOverride(channel, status));
  }

  return {
    ...catalog,
    channels: catalog.channels.map((channel) => enforceHotlistCollectionPolicy(
      channelsByKey.get(text(channel.f_channel_key)),
    )),
  };
}

export function loadChannelAvailabilityOverrides(filePath = availabilityOverridesPath) {
  return readOverrides(filePath);
}
