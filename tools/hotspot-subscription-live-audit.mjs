import crypto from "node:crypto";
import fs from "node:fs";
import path from "node:path";
import process from "node:process";

import {
  applyChannelAvailabilityOverrides,
  availabilityOverridesPath,
  loadChannelAvailabilityOverrides,
} from "./hotspot-channel-availability-overrides.mjs";

const projectRoot = path.resolve(import.meta.dirname, "..");
const catalogPath = path.join(
  projectRoot,
  "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json",
);
const validationSnapshotPath = path.join(
  projectRoot,
  "docs/product-planning/data/hotspot-reference-coverage/rss-bridge-live-validation.snapshot.json",
);
const parameterizedValidationSnapshotPath = path.join(
  projectRoot,
  "docs/product-planning/data/hotspot-reference-coverage/parameterized-channel-live-validation.snapshot.json",
);
const ILLUSTRATIVE_EXAMPLE_CHANNELS = new Set([
  "catalog-rss-github-bridge-cssselectorbridge-default-b3e212008b7a",
  "catalog-rss-github-bridge-cssselectorcomplexbridge-default-a6c501b90111",
  "catalog-rss-github-bridge-cssselectorfeedexpanderbridge-default-5043c7b5c3f1",
  "catalog-rss-github-bridge-sitemapbridge-default-3cd4989513cc",
]);

function text(value) {
  return String(value ?? "").trim();
}

function parseArgs(argv) {
  const options = {
    command: "prepare",
    outputDir: path.join(process.env.TMPDIR || "/tmp", "pip-studio-subscription-live-audit"),
    rsshubBaseUrl: process.env.HOTSPOT_RSSHUB_BASE_URL || "http://127.0.0.1:1200",
    rssBridgeBaseUrl: process.env.HOTSPOT_RSS_BRIDGE_BASE_URL || "http://127.0.0.1:3000",
    provider: "all",
    templateVersion: "",
    validationStatus: "NETWORK_RESTRICTED",
    sourceDir: "",
    retryDir: "",
  };
  const values = [...argv];
  if (values[0] && !values[0].startsWith("--")) options.command = values.shift();
  while (values.length) {
    const key = values.shift();
    const value = values.shift();
    if (!value) throw new Error(`missing value for ${key}`);
    if (key === "--output-dir") options.outputDir = path.resolve(value);
    else if (key === "--rsshub-base-url") options.rsshubBaseUrl = value;
    else if (key === "--rss-bridge-base-url") options.rssBridgeBaseUrl = value;
    else if (key === "--provider") options.provider = text(value).toLowerCase();
    else if (key === "--template-version") options.templateVersion = text(value);
    else if (key === "--validation-status") options.validationStatus = text(value).toUpperCase();
    else if (key === "--source-dir") options.sourceDir = path.resolve(value);
    else if (key === "--retry-dir") options.retryDir = path.resolve(value);
    else throw new Error(`unsupported argument: ${key}`);
  }
  if (!["all", "direct", "rsshub", "rss-bridge"].includes(options.provider)) {
    throw new Error(`unsupported provider filter: ${options.provider}`);
  }
  return options;
}

function readJsonLines(filePath) {
  if (!fs.existsSync(filePath)) return [];
  return fs.readFileSync(filePath, "utf8")
    .split(/\r?\n/u)
    .filter(Boolean)
    .map((line) => JSON.parse(line));
}

function trimBaseUrl(value) {
  return text(value).replace(/[?&/]+$/u, "");
}

function containsPlaceholder(value) {
  let source = text(value);
  for (let index = 0; index < 2; index += 1) {
    try {
      const decoded = decodeURIComponent(source);
      if (decoded === source) break;
      source = decoded;
    } catch {
      break;
    }
  }
  return source.includes("*")
    || /:[A-Za-z][A-Za-z0-9_-]*(?:[{][^}]*[}])?(?:[?])?/u.test(source)
    || /[{][^}]+[}]/u.test(source)
    || /[$][{][^}]+[}]/u.test(source);
}

function requiredParameters(channel) {
  const required = channel?.f_template_schema_json?.required;
  return Array.isArray(required) ? required.map(text).filter(Boolean) : [];
}

function anyOfRequiredParameters(channel) {
  const required = channel?.f_template_schema_json?.anyOfRequired;
  return Array.isArray(required) ? required.map(text).filter(Boolean) : [];
}

function requiresUserInput(channel) {
  return requiredParameters(channel).length > 0
    || anyOfRequiredParameters(channel).length > 0;
}

function providerType(channel) {
  return text(channel?.f_config_json?.providerType).toLowerCase();
}

function requiredProviderConfig(channel) {
  const compliance = channel?.f_compliance_json || {};
  const schema = channel?.f_template_schema_json || {};
  return [...new Set([
    ...(Array.isArray(schema.serverPrerequisites?.requiredConfigKeys)
      ? schema.serverPrerequisites.requiredConfigKeys
      : []),
    ...(Array.isArray(compliance.requiredConfigKeys) ? compliance.requiredConfigKeys : []),
    ...(Array.isArray(compliance.runtimeRequirements?.requiredConfigKeys)
      ? compliance.runtimeRequirements.requiredConfigKeys
      : []),
  ].map(text).filter(Boolean))].sort();
}

function hasPublicTwitterTimelineFallback(channel) {
  const config = channel?.f_config_json || {};
  return providerType(channel) === "rsshub"
    && text(config.route).startsWith("/twitter/user/")
    && config.requiresInstantiation !== true;
}

function providerPrerequisite(channel, options) {
  if (providerType(channel) === "rss-bridge" && !trimBaseUrl(options.rssBridgeBaseUrl)) {
    return "rss_bridge_not_provisioned";
  }
  const required = requiredProviderConfig(channel);
  if (required.length > 0 && !hasPublicTwitterTimelineFallback(channel)) {
    return "provider_configuration_required";
  }
  return "";
}

function hiddenParameterizedChannelExclusion(channel) {
  if (channel.f_subscription_catalog_visible === true) return null;
  const reasonCode = text(channel.f_compliance_json?.reasonCode);
  if (reasonCode === "rss_bridge_shared_global_context") {
    return {
      reason: "shared_global_context_not_instantiable",
      parameters: [],
    };
  }
  if (reasonCode === "rss_bridge_server_configuration_required") {
    return {
      reason: "provider_configuration_required",
      parameters: requiredProviderConfig(channel),
    };
  }
  if (reasonCode === "rss_bridge_missing_from_runtime") {
    return {
      reason: "provider_runtime_unavailable",
      parameters: [],
    };
  }
  return {
    reason: "subscription_catalog_hidden",
    parameters: [],
  };
}

function bridgeDefaultParameters(channel) {
  const configured = channel?.f_config_json?.bridgeParameters || {};
  const properties = channel?.f_template_schema_json?.properties || {};
  const defaults = {};
  for (const [key, property] of Object.entries(properties)) {
    if (property && typeof property === "object" && text(property.default)) {
      defaults[key] = text(property.default);
    }
  }
  return { ...defaults, ...configured };
}

function canInstantiateWithoutInput(channel) {
  return providerType(channel) === "rss-bridge"
    && text(channel.f_entry_type) === "bridge_template"
    && !requiresUserInput(channel);
}

function runtimeUrl(channel, options) {
  const direct = text(channel.f_source_url)
    || text(channel?.f_config_json?.feedUrl)
    || text(channel?.f_config_json?.rssUrl)
    || text(channel?.f_config_json?.feed_url);
  if (direct) return direct;
  const config = channel.f_config_json || {};
  const runtimeProviderType = text(config.runtimeProviderType || config.providerType).toLowerCase();
  if (runtimeProviderType === "rsshub") {
    const route = text(config.route) || text(config.routeTemplate);
    if (!route || containsPlaceholder(route)) return "";
    return `${trimBaseUrl(options.rsshubBaseUrl)}/${route.replace(/^\/+/, "")}`;
  }
  if (runtimeProviderType === "rss-bridge") {
    const bridge = text(config.bridgeName) || text(config.route) || text(config.routeTemplate);
    if (!bridge || containsPlaceholder(bridge)) return "";
    const query = new URLSearchParams({ action: "display", bridge });
    const context = text(config.bridgeContext);
    if (context
        && !["default", "global"].includes(context.toLowerCase())
        && !/^\d+$/u.test(context)) {
      query.set("context", context);
    }
    for (const [key, value] of Object.entries(bridgeDefaultParameters(channel))) {
      if (text(value)) query.set(key, text(value));
    }
    query.set("format", "Atom");
    return `${trimBaseUrl(options.rssBridgeBaseUrl)}/?${query}`;
  }
  return "";
}

function parameterExample(property) {
  if (!property || typeof property !== "object") return "";
  if (property.exampleValidation === "illustrative") return "";
  return text(property.example) || text(property.default);
}

function parameterizedExampleValues(channel) {
  const schema = channel?.f_template_schema_json || {};
  const properties = schema.properties && typeof schema.properties === "object"
    ? schema.properties
    : {};
  const required = requiredParameters(channel);
  const anyOfRequired = anyOfRequiredParameters(channel);
  const sensitive = Object.entries(properties)
    .filter(([, property]) => property?.sensitive === true)
    .map(([key]) => key);
  const requiredSensitive = sensitive.filter((key) => required.includes(key));
  if (requiredSensitive.length > 0) {
    return { values: null, reason: "sensitive_parameter", parameters: requiredSensitive };
  }
  const values = {};
  const missing = [];
  for (const key of required) {
    const value = parameterExample(properties[key]);
    if (!value) missing.push(key);
    else values[key] = value;
  }
  if (anyOfRequired.length > 0) {
    const selected = anyOfRequired.find((key) => {
      if (sensitive.includes(key)) return false;
      const value = parameterExample(properties[key]).toLowerCase();
      return value && !["false", "0", "off", "no"].includes(value);
    });
    if (!selected) missing.push(`anyOf(${anyOfRequired.join("|")})`);
    else values[selected] = parameterExample(properties[selected]);
  }
  if (missing.length > 0) {
    return { values: null, reason: "documented_example_missing", parameters: missing };
  }
  for (const [key, property] of Object.entries(properties)) {
    if (values[key] || sensitive.includes(key)) continue;
    const value = parameterExample(property);
    if (value) values[key] = value;
  }
  return { values, reason: "", parameters: [] };
}

function encodePathValue(value, catchAll = false) {
  if (!catchAll) return encodeURIComponent(text(value));
  return text(value).split("/").map((part) => encodeURIComponent(part)).join("/");
}

function normalizeRenderedUrl(value) {
  const source = text(value);
  const schemeIndex = source.indexOf("://");
  const prefix = schemeIndex < 0 ? "" : source.slice(0, schemeIndex + 3);
  const remainder = schemeIndex < 0 ? source : source.slice(schemeIndex + 3);
  const queryIndex = remainder.indexOf("?");
  let renderedPath = queryIndex < 0 ? remainder : remainder.slice(0, queryIndex);
  const suffix = queryIndex < 0 ? "" : remainder.slice(queryIndex);
  renderedPath = renderedPath.replace(/\/{2,}/gu, "/");
  if (renderedPath.length > 1 && renderedPath.endsWith("/")) {
    renderedPath = renderedPath.slice(0, -1);
  }
  return `${prefix}${renderedPath}${suffix}`;
}

function renderParameterizedRoute(template, values) {
  let rendered = text(template).replace(
    /\{(?:(urlEncode):)?([A-Za-z][A-Za-z0-9_]*)\}/gu,
    (placeholder, urlEncode, key) => {
      const value = text(values[key]);
      if (!value) throw new Error(`missing template parameter: ${key}`);
      return encodePathValue(value, !urlEncode);
    },
  );
  let skippedOptional = false;
  rendered = rendered.replace(
    /(\/?):([A-Za-z0-9_]+)(?:\{([^}]*)\})?(\?)?/gu,
    (placeholder, slash, key, catchAll, optional) => {
      const value = text(values[key]);
      if (!value && !optional) throw new Error(`missing route parameter: ${key}`);
      if (!value) {
        skippedOptional = true;
        return "";
      }
      if (skippedOptional) throw new Error(`route parameter follows an omitted optional value: ${key}`);
      if (key === "routeParams") return `${slash}${value}`;
      return `${slash}${encodePathValue(value, Boolean(catchAll))}`;
    },
  );
  if (/\{(?:(?:urlEncode):)?[A-Za-z][A-Za-z0-9_]*\}/u.test(rendered)
      || /(\/?):[A-Za-z0-9_]+(?:\{[^}]*\})?\??/u.test(rendered)) {
    throw new Error("rendered URL still contains placeholders");
  }
  return normalizeRenderedUrl(rendered);
}

function withRouteParameters(channel, values) {
  const schema = channel?.f_template_schema_json || {};
  const keys = Array.isArray(schema.routeParameterKeys)
    ? schema.routeParameterKeys.map(text).filter(Boolean)
    : [];
  if (keys.length === 0) return values;
  const encoded = keys
    .filter((key) => text(values[key]))
    .map((key) => `${encodeURIComponent(key)}=${encodeURIComponent(text(values[key]))}`);
  if (schema.routeParameterRequired === true && encoded.length === 0) {
    throw new Error("route parameter is required");
  }
  return encoded.length > 0 ? { ...values, routeParams: encoded.join("&") } : values;
}

function parameterizedRuntimeUrl(channel, values, options) {
  const config = channel?.f_config_json || {};
  const renderedValues = withRouteParameters(channel, values);
  const directTemplate = text(config.feedUrlTemplate || config.urlTemplate);
  if (directTemplate) return renderParameterizedRoute(directTemplate, renderedValues);
  const routeTemplate = text(config.routeTemplate || config.route);
  if (!routeTemplate) throw new Error("route template is missing");
  if (/^https?:\/\//iu.test(routeTemplate)) {
    return renderParameterizedRoute(routeTemplate, renderedValues);
  }
  const runtimeProvider = text(config.runtimeProviderType || config.providerType).toLowerCase();
  if (runtimeProvider === "rss-bridge") {
    const bridge = text(config.bridgeName || routeTemplate);
    if (!bridge) throw new Error("RSS-Bridge name is missing");
    const query = new URLSearchParams({ action: "display", bridge });
    const context = text(config.bridgeContext);
    if (context
        && !["default", "global"].includes(context.toLowerCase())
        && !/^\d+$/u.test(context)) {
      query.set("context", context);
    }
    for (const [key, value] of Object.entries(renderedValues)) {
      if (text(value)) query.set(key, text(value));
    }
    query.set("format", "Atom");
    return `${trimBaseUrl(options.rssBridgeBaseUrl)}/?${query}`;
  }
  const route = renderParameterizedRoute(routeTemplate, renderedValues);
  return `${trimBaseUrl(options.rsshubBaseUrl)}/${route.replace(/^\/+/, "")}`;
}

function parameterizedChannels(catalog, options) {
  const platformKeys = new Map(catalog.platforms.map((platform) => [
    String(platform.f_id),
    text(platform.f_platform_key),
  ]));
  const channels = [];
  const exclusions = [];
  for (const channel of catalog.channels) {
    if (channel.f_subscription_enabled !== true || !requiresUserInput(channel)) continue;
    const channelProvider = providerType(channel) || "direct";
    if (options.provider !== "all" && channelProvider !== options.provider) continue;
    if (options.templateVersion && text(channel.f_template_version) !== options.templateVersion) continue;
    const hiddenExclusion = hiddenParameterizedChannelExclusion(channel);
    if (hiddenExclusion) {
      exclusions.push({
        channelKey: channel.f_channel_key,
        ...hiddenExclusion,
      });
      continue;
    }
    const prerequisite = providerPrerequisite(channel, options);
    if (prerequisite) {
      exclusions.push({
        channelKey: channel.f_channel_key,
        reason: prerequisite,
        parameters: requiredProviderConfig(channel),
      });
      continue;
    }
    if (ILLUSTRATIVE_EXAMPLE_CHANNELS.has(channel.f_channel_key)) {
      exclusions.push({
        channelKey: channel.f_channel_key,
        reason: "public_reusable_example_unavailable",
        parameters: requiredParameters(channel),
      });
      continue;
    }
    const example = parameterizedExampleValues(channel);
    if (!example.values) {
      exclusions.push({
        channelKey: channel.f_channel_key,
        reason: example.reason,
        parameters: example.parameters,
      });
      continue;
    }
    try {
      channels.push({
        ...channel,
        platformKey: platformKeys.get(String(channel.f_platform_id)) || "unknown",
        resolvedUrl: parameterizedRuntimeUrl(channel, example.values, options),
      });
    } catch (error) {
      exclusions.push({
        channelKey: channel.f_channel_key,
        reason: "example_render_failed",
        parameters: [],
        message: text(error?.message),
      });
    }
  }
  return { channels, exclusions };
}

function prepareParameterized(options) {
  const catalog = JSON.parse(fs.readFileSync(catalogPath, "utf8"));
  const { channels, exclusions } = parameterizedChannels(catalog, options);
  const workbookHash = catalogDigest(catalog.catalogHash, channels);
  fs.mkdirSync(options.outputDir, { recursive: true });
  const baselinePath = path.join(options.outputDir, "baseline.jsonl");
  const resultPath = path.join(options.outputDir, "live-probe-results.jsonl");
  const metadataPath = path.join(options.outputDir, "metadata.json");
  const records = channels.map((channel) => JSON.stringify({
    workbookHash,
    inventoryKey: `CHANNEL:${channel.f_id}`,
    channelKind: "rss",
    channelName: channel.f_channel_name,
    expectedMode: "rss",
    platformKey: channel.platformKey,
    channelKey: channel.f_channel_key,
    configHash: channel.f_config_hash,
    sourceUrl: channel.resolvedUrl,
    directoryType: "参数模板示例",
    status: "NOT_TESTED",
  }));
  fs.writeFileSync(baselinePath, records.length > 0 ? `${records.join("\n")}\n` : "", "utf8");
  fs.writeFileSync(metadataPath, `${JSON.stringify({
    schemaVersion: "subscription-parameterized-live-audit-v1",
    generatedAt: new Date().toISOString(),
    provider: options.provider,
    templateVersion: options.templateVersion,
    catalogHash: catalog.catalogHash,
    workbookHash,
    channelCount: channels.length,
    parameterizedTemplateCount: catalog.channels.filter(requiresUserInput).length,
    directCount: channels.filter((channel) => providerType(channel) === "direct").length,
    rsshubCount: channels.filter((channel) => providerType(channel) === "rsshub").length,
    rssBridgeCount: channels.filter((channel) => providerType(channel) === "rss-bridge").length,
    exclusionCounts: exclusions.reduce((counts, item) => ({
      ...counts,
      [item.reason]: (counts[item.reason] || 0) + 1,
    }), {}),
    exclusions,
    baselinePath,
    resultPath,
  }, null, 2)}\n`, "utf8");
  console.log(JSON.stringify({
    baselinePath,
    resultPath,
    metadataPath,
    channelCount: channels.length,
    exclusionCount: exclusions.length,
    exclusionCounts: exclusions.reduce((counts, item) => ({
      ...counts,
      [item.reason]: (counts[item.reason] || 0) + 1,
    }), {}),
  }, null, 2));
}

function zeroInputChannels(catalog, options) {
  const platformKeys = new Map(catalog.platforms.map((platform) => [
    String(platform.f_id),
    text(platform.f_platform_key),
  ]));
  const anomalies = [];
  const channels = [];
  for (const channel of catalog.channels) {
    const zeroInputTemplate = canInstantiateWithoutInput(channel);
    const explicitlyIneligible = channel?.f_config_json?.liveValidationEligible === false;
    if (channel.f_subscription_enabled !== true
        || (channel.f_lifecycle_status !== "active" && !zeroInputTemplate)
        || channel.f_config_status !== "ready"
        || channel.f_compliance_status !== "allowed"
        || channel.f_manual_required === true
        || explicitlyIneligible) {
      continue;
    }
    const required = requiredParameters(channel);
    const anyOfRequired = anyOfRequiredParameters(channel);
    const requiresInstantiation = channel?.f_config_json?.requiresInstantiation === true;
    const prerequisite = providerPrerequisite(channel, options);
    const resolvedUrl = runtimeUrl(channel, options);
    const markedFollowable = channel.f_followable === true;
    if (markedFollowable && (required.length > 0
        || anyOfRequired.length > 0
        || (requiresInstantiation && !zeroInputTemplate)
        || prerequisite
        || !resolvedUrl)) {
      anomalies.push({
        channelId: channel.f_id,
        channelKey: channel.f_channel_key,
        channelName: channel.f_channel_name,
        requiredParameters: required,
        anyOfRequiredParameters: anyOfRequired,
        requiresInstantiation,
        providerPrerequisite: prerequisite,
        requiredProviderConfig: requiredProviderConfig(channel),
        resolvedUrl: resolvedUrl ? "available" : "missing",
      });
    }
    if (required.length > 0
        || anyOfRequired.length > 0
        || (requiresInstantiation && !zeroInputTemplate)
        || prerequisite
        || !resolvedUrl) continue;
    channels.push({
      ...channel,
      platformKey: platformKeys.get(String(channel.f_platform_id)) || "unknown",
      resolvedUrl,
    });
  }
  return { channels, anomalies };
}

function catalogDigest(catalogHash, channels) {
  return crypto.createHash("sha256")
    .update(`${catalogHash}\n${channels.map((channel) => channel.f_id).join("\n")}`)
    .digest("hex");
}

function prepare(options) {
  const catalog = applyChannelAvailabilityOverrides(
    JSON.parse(fs.readFileSync(catalogPath, "utf8")),
  );
  const { channels: allChannels, anomalies } = zeroInputChannels(catalog, options);
  const channels = options.provider === "all"
    ? allChannels
    : allChannels.filter((channel) => {
      const channelProvider = providerType(channel) || "direct";
      return channelProvider === options.provider;
    });
  const scopedChannels = options.templateVersion
    ? channels.filter((channel) => text(channel.f_template_version) === options.templateVersion)
    : channels;
  const workbookHash = catalogDigest(catalog.catalogHash, scopedChannels);
  fs.mkdirSync(options.outputDir, { recursive: true });
  const baselinePath = path.join(options.outputDir, "baseline.jsonl");
  const resultPath = path.join(options.outputDir, "live-probe-results.jsonl");
  const metadataPath = path.join(options.outputDir, "metadata.json");
  const records = scopedChannels.map((channel) => JSON.stringify({
    workbookHash,
    inventoryKey: `CHANNEL:${channel.f_id}`,
    channelKind: "rss",
    channelName: channel.f_channel_name,
    expectedMode: "rss",
    platformKey: channel.platformKey,
    channelKey: channel.f_channel_key,
    configHash: channel.f_config_hash,
    sourceUrl: channel.resolvedUrl,
    directoryType: "固定频道",
    status: "NOT_TESTED",
  }));
  fs.writeFileSync(baselinePath, `${records.join("\n")}\n`, "utf8");
  fs.writeFileSync(metadataPath, `${JSON.stringify({
    schemaVersion: "subscription-zero-input-live-audit-v1",
    generatedAt: new Date().toISOString(),
    provider: options.provider,
    templateVersion: options.templateVersion,
    catalogHash: catalog.catalogHash,
    workbookHash,
    channelCount: scopedChannels.length,
    directCount: scopedChannels.filter((channel) => text(channel.f_source_url)).length,
    rsshubCount: scopedChannels.filter((channel) => channel?.f_config_json?.providerType === "rsshub").length,
    rssBridgeCount: scopedChannels.filter((channel) => channel?.f_config_json?.providerType === "rss-bridge").length,
    excludedProviderConfigurationCount: catalog.channels.filter((channel) => (
      channel?.f_subscription_enabled === true
        && providerPrerequisite(channel, options) === "provider_configuration_required"
    )).length,
    excludedRssBridgeCount: catalog.channels.filter((channel) => (
      channel?.f_subscription_enabled === true
        && providerPrerequisite(channel, options) === "rss_bridge_not_provisioned"
    )).length,
    catalogAnomalies: anomalies,
    baselinePath,
    resultPath,
  }, null, 2)}\n`, "utf8");
  console.log(JSON.stringify({
    baselinePath,
    resultPath,
    metadataPath,
    channelCount: scopedChannels.length,
    catalogAnomalyCount: anomalies.length,
    anomalies,
  }, null, 2));
}

function reuseResults(options, includeFailures = false) {
  if (!options.sourceDir) throw new Error("reuse requires --source-dir");
  const metadata = JSON.parse(fs.readFileSync(path.join(options.outputDir, "metadata.json"), "utf8"));
  const baseline = readJsonLines(path.join(options.outputDir, "baseline.jsonl"));
  const sourceBaseline = new Map(readJsonLines(path.join(options.sourceDir, "baseline.jsonl"))
    .map((target) => [`${target.channelKey}\n${target.sourceUrl}`, target]));
  const sourceMetadata = JSON.parse(fs.readFileSync(path.join(options.sourceDir, "metadata.json"), "utf8"));
  const sourceResults = new Map(readJsonLines(path.join(options.sourceDir, "live-probe-results.jsonl"))
    .filter((result) => result.workbookHash === sourceMetadata.workbookHash)
    .map((result) => [result.inventoryKey, result]));
  const reused = [];
  for (const target of baseline) {
    const sourceTarget = sourceBaseline.get(`${target.channelKey}\n${target.sourceUrl}`);
    const sourceResult = sourceTarget ? sourceResults.get(sourceTarget.inventoryKey) : null;
    if (!sourceResult
        || (!includeFailures && !["PASS", "PASS_WITH_FALLBACK"].includes(sourceResult.status))) {
      continue;
    }
    reused.push({
      ...sourceResult,
      workbookHash: metadata.workbookHash,
      inventoryKey: target.inventoryKey,
      platformKey: target.platformKey,
      channelKey: target.channelKey,
      configHash: target.configHash,
      validationEnvironment: `${sourceResult.validationEnvironment || "live-audit"}-reused`,
    });
  }
  fs.writeFileSync(
    path.join(options.outputDir, "live-probe-results.jsonl"),
    reused.length > 0 ? `${reused.map((result) => JSON.stringify(result)).join("\n")}\n` : "",
    "utf8",
  );
  console.log(JSON.stringify({
    reusedResultCount: reused.length,
    includeFailures,
    remainingCount: baseline.length - reused.length,
  }, null, 2));
}

function publishRssBridgeValidation(options) {
  const metadata = JSON.parse(fs.readFileSync(path.join(options.outputDir, "metadata.json"), "utf8"));
  const baseline = new Map(readJsonLines(path.join(options.outputDir, "baseline.jsonl"))
    .map((target) => [target.inventoryKey, target]));
  const results = readJsonLines(path.join(options.outputDir, "live-probe-results.jsonl"))
    .filter((result) => result.workbookHash === metadata.workbookHash)
    .map((result) => {
      const target = baseline.get(result.inventoryKey);
      if (!target) throw new Error(`validation result has no target: ${result.inventoryKey}`);
      return {
        channelKey: target.channelKey,
        configHash: target.configHash,
        sourceUrl: target.sourceUrl,
        status: result.status,
        reasonCode: result.reasonCode,
        statusCode: result.statusCode,
        itemCount: result.itemCount,
        message: result.message,
        validationEnvironment: result.validationEnvironment,
        completedAt: result.completedAt,
      };
    })
    .sort((left, right) => left.channelKey.localeCompare(right.channelKey));
  if (results.length !== baseline.size) {
    throw new Error(`RSS-Bridge validation incomplete: ${results.length}/${baseline.size}`);
  }
  const output = {
    schemaVersion: "rss-bridge-live-validation-v1",
    generatedAt: new Date().toISOString(),
    templateVersion: metadata.templateVersion,
    runtimeBaseUrl: trimBaseUrl(options.rssBridgeBaseUrl),
    resultCount: results.length,
    results,
  };
  fs.writeFileSync(validationSnapshotPath, `${JSON.stringify(output, null, 2)}\n`, "utf8");
  console.log(JSON.stringify({ outputPath: validationSnapshotPath, resultCount: results.length }, null, 2));
}

function publishParameterizedValidation(options) {
  const metadata = JSON.parse(fs.readFileSync(path.join(options.outputDir, "metadata.json"), "utf8"));
  if (!text(metadata.schemaVersion).includes("parameterized")) {
    throw new Error(`Not a parameterized audit directory: ${metadata.schemaVersion}`);
  }
  const baseline = new Map(readJsonLines(path.join(options.outputDir, "baseline.jsonl"))
    .map((target) => [target.inventoryKey, target]));
  const results = readJsonLines(path.join(options.outputDir, "live-probe-results.jsonl"))
    .filter((result) => result.workbookHash === metadata.workbookHash)
    .map((result) => {
      const target = baseline.get(result.inventoryKey);
      if (!target) throw new Error(`validation result has no target: ${result.inventoryKey}`);
      return {
        channelKey: target.channelKey,
        configHash: target.configHash,
        status: result.status,
        reasonCode: result.reasonCode,
        statusCode: Number(result.statusCode || 0),
        itemCount: Number(result.itemCount || 0),
        latencyMillis: Number(result.latencyMillis || 0),
        validationEnvironment: result.validationEnvironment,
        completedAt: result.completedAt,
      };
    })
    .sort((left, right) => left.channelKey.localeCompare(right.channelKey));
  if (results.length !== baseline.size) {
    throw new Error(`Parameterized validation incomplete: ${results.length}/${baseline.size}`);
  }
  const output = {
    schemaVersion: "parameterized-channel-live-validation-v1",
    generatedAt: new Date().toISOString(),
    catalogHash: metadata.catalogHash,
    eligibleChannelCount: baseline.size,
    exclusionCounts: metadata.exclusionCounts || {},
    exclusions: metadata.exclusions || [],
    statusCounts: results.reduce((counts, result) => ({
      ...counts,
      [result.status]: (counts[result.status] || 0) + 1,
    }), {}),
    results,
  };
  fs.writeFileSync(
    parameterizedValidationSnapshotPath,
    `${JSON.stringify(output, null, 2)}\n`,
    "utf8",
  );
  console.log(JSON.stringify({
    outputPath: parameterizedValidationSnapshotPath,
    resultCount: results.length,
  }, null, 2));
}

function prepareStatusRecheck(options) {
  const catalog = applyChannelAvailabilityOverrides(
    JSON.parse(fs.readFileSync(catalogPath, "utf8")),
  );
  const platformKeys = new Map(catalog.platforms.map((platform) => [
    String(platform.f_id),
    text(platform.f_platform_key),
  ]));
  const channels = catalog.channels.filter((channel) => {
    const zeroInputTemplate = canInstantiateWithoutInput(channel);
    if (channel.f_subscription_enabled !== true
        || channel.f_config_status !== "ready"
        || channel.f_compliance_status !== "allowed"
        || channel.f_manual_required === true
        || requiresUserInput(channel)
        || (channel?.f_config_json?.requiresInstantiation === true && !zeroInputTemplate)
        || providerPrerequisite(channel, options)
        || !runtimeUrl(channel, options)
        || text(channel?.f_compliance_json?.validationStatus).toUpperCase()
          !== options.validationStatus) {
      return false;
    }
    const channelProvider = providerType(channel) || "direct";
    return options.provider === "all" || channelProvider === options.provider;
  }).map((channel) => ({
    ...channel,
    platformKey: platformKeys.get(String(channel.f_platform_id)) || "unknown",
    resolvedUrl: runtimeUrl(channel, options),
  }));
  const workbookHash = catalogDigest(catalog.catalogHash, channels);
  fs.mkdirSync(options.outputDir, { recursive: true });
  const baselinePath = path.join(options.outputDir, "baseline.jsonl");
  const resultPath = path.join(options.outputDir, "live-probe-results.jsonl");
  const metadataPath = path.join(options.outputDir, "metadata.json");
  const records = channels.map((channel) => JSON.stringify({
    workbookHash,
    inventoryKey: `CHANNEL:${channel.f_id}`,
    channelKind: "rss",
    channelName: channel.f_channel_name,
    expectedMode: "rss",
    platformKey: channel.platformKey,
    channelKey: channel.f_channel_key,
    sourceUrl: channel.resolvedUrl,
    directoryType: "固定频道",
    status: "NOT_TESTED",
  }));
  fs.writeFileSync(baselinePath, records.length > 0 ? `${records.join("\n")}\n` : "", "utf8");
  fs.writeFileSync(metadataPath, `${JSON.stringify({
    schemaVersion: "subscription-zero-input-status-recheck-v1",
    generatedAt: new Date().toISOString(),
    provider: options.provider,
    validationStatus: options.validationStatus,
    catalogHash: catalog.catalogHash,
    workbookHash,
    channelCount: channels.length,
    baselinePath,
    resultPath,
  }, null, 2)}\n`, "utf8");
  console.log(JSON.stringify({
    baselinePath,
    resultPath,
    metadataPath,
    validationStatus: options.validationStatus,
    channelCount: channels.length,
  }, null, 2));
}

function prepareRetry(options) {
  if (!options.sourceDir) throw new Error("retry requires --source-dir");
  const sourceMetadata = JSON.parse(fs.readFileSync(path.join(options.sourceDir, "metadata.json"), "utf8"));
  const sourceBaseline = readJsonLines(path.join(options.sourceDir, "baseline.jsonl"));
  const sourceResults = new Map();
  for (const result of readJsonLines(path.join(options.sourceDir, "live-probe-results.jsonl"))) {
    if (result.workbookHash === sourceMetadata.workbookHash) {
      sourceResults.set(result.inventoryKey, result);
    }
  }
  const targets = sourceBaseline.filter((target) => {
    const status = sourceResults.get(target.inventoryKey)?.status || "NOT_RUN";
    return status !== "PASS" && status !== "PASS_WITH_FALLBACK";
  });
  const workbookHash = crypto.createHash("sha256")
    .update(`${sourceMetadata.catalogHash}\nretry\n${targets.map((target) => target.inventoryKey).join("\n")}`)
    .digest("hex");
  fs.mkdirSync(options.outputDir, { recursive: true });
  const baselinePath = path.join(options.outputDir, "baseline.jsonl");
  const resultPath = path.join(options.outputDir, "live-probe-results.jsonl");
  const metadataPath = path.join(options.outputDir, "metadata.json");
  const records = targets.map((target) => JSON.stringify({
    ...target,
    workbookHash,
    status: "NOT_TESTED",
  }));
  fs.writeFileSync(baselinePath, records.length > 0 ? `${records.join("\n")}\n` : "", "utf8");
  fs.writeFileSync(metadataPath, `${JSON.stringify({
    ...sourceMetadata,
    schemaVersion: "subscription-zero-input-live-audit-retry-v1",
    generatedAt: new Date().toISOString(),
    workbookHash,
    channelCount: targets.length,
    retrySourceDir: options.sourceDir,
    retrySourceWorkbookHash: sourceMetadata.workbookHash,
    baselinePath,
    resultPath,
  }, null, 2)}\n`, "utf8");
  console.log(JSON.stringify({
    baselinePath,
    resultPath,
    metadataPath,
    channelCount: targets.length,
    retrySourceDir: options.sourceDir,
  }, null, 2));
}

function mergeRetry(options) {
  if (!options.sourceDir || !options.retryDir) {
    throw new Error("merge requires --source-dir and --retry-dir");
  }
  const sourceMetadata = JSON.parse(fs.readFileSync(path.join(options.sourceDir, "metadata.json"), "utf8"));
  const retryMetadata = JSON.parse(fs.readFileSync(path.join(options.retryDir, "metadata.json"), "utf8"));
  if (sourceMetadata.catalogHash !== retryMetadata.catalogHash) {
    throw new Error("source and retry catalog hashes do not match");
  }
  const sourceResults = new Map(readJsonLines(path.join(options.sourceDir, "live-probe-results.jsonl"))
    .filter((result) => result.workbookHash === sourceMetadata.workbookHash)
    .map((result) => [result.inventoryKey, result]));
  const retryResults = new Map(readJsonLines(path.join(options.retryDir, "live-probe-results.jsonl"))
    .filter((result) => result.workbookHash === retryMetadata.workbookHash)
    .map((result) => [result.inventoryKey, result]));
  const baseline = readJsonLines(path.join(options.sourceDir, "baseline.jsonl"));
  const merged = baseline.map((target) => {
    const result = retryResults.get(target.inventoryKey) || sourceResults.get(target.inventoryKey);
    if (!result) throw new Error(`missing probe result for ${target.inventoryKey}`);
    return {
      ...result,
      workbookHash: sourceMetadata.workbookHash,
    };
  });
  fs.mkdirSync(options.outputDir, { recursive: true });
  const baselinePath = path.join(options.outputDir, "baseline.jsonl");
  const resultPath = path.join(options.outputDir, "live-probe-results.jsonl");
  fs.writeFileSync(baselinePath, fs.readFileSync(path.join(options.sourceDir, "baseline.jsonl"), "utf8"), "utf8");
  fs.writeFileSync(resultPath, `${merged.map((result) => JSON.stringify(result)).join("\n")}\n`, "utf8");
  fs.writeFileSync(path.join(options.outputDir, "metadata.json"), `${JSON.stringify({
    ...sourceMetadata,
    schemaVersion: "subscription-zero-input-live-audit-merged-v1",
    generatedAt: new Date().toISOString(),
    mergedRetryDir: options.retryDir,
    baselinePath,
    resultPath,
  }, null, 2)}\n`, "utf8");
  console.log(JSON.stringify({
    baselinePath,
    resultPath,
    channelCount: merged.length,
    retriedCount: retryResults.size,
  }, null, 2));
}

function csvCell(value) {
  const source = String(value ?? "");
  return /[",\n\r]/u.test(source) ? `"${source.replaceAll('"', '""')}"` : source;
}

function summarize(options) {
  const metadataPath = path.join(options.outputDir, "metadata.json");
  const baselinePath = path.join(options.outputDir, "baseline.jsonl");
  const resultPath = path.join(options.outputDir, "live-probe-results.jsonl");
  const metadata = JSON.parse(fs.readFileSync(metadataPath, "utf8"));
  const catalogAnomalies = Array.isArray(metadata.catalogAnomalies)
    ? metadata.catalogAnomalies
    : [];
  const baseline = new Map(fs.readFileSync(baselinePath, "utf8")
    .split(/\r?\n/u)
    .filter(Boolean)
    .map((line) => {
      const record = JSON.parse(line);
      return [record.inventoryKey, record];
    }));
  const latest = new Map();
  if (fs.existsSync(resultPath)) {
    for (const line of fs.readFileSync(resultPath, "utf8").split(/\r?\n/u).filter(Boolean)) {
      const record = JSON.parse(line);
      if (record.workbookHash === metadata.workbookHash) latest.set(record.inventoryKey, record);
    }
  }
  const statusCounts = {};
  const failures = [];
  let itemCount = 0;
  for (const [inventoryKey, target] of baseline) {
    const result = latest.get(inventoryKey);
    const status = result?.status || "NOT_RUN";
    statusCounts[status] = (statusCounts[status] || 0) + 1;
    itemCount += Number(result?.itemCount || 0);
    if (status !== "PASS" && status !== "PASS_WITH_FALLBACK") {
      failures.push({
        inventoryKey,
        platformKey: target.platformKey,
        channelKey: target.channelKey,
        channelName: target.channelName,
        sourceUrl: target.sourceUrl,
        status,
        reasonCode: result?.reasonCode || "not_run",
        statusCode: result?.statusCode || 0,
        errorCode: result?.errorCode || "",
        message: result?.message || "",
      });
    }
  }
  const summary = {
    schemaVersion: text(metadata.schemaVersion).includes("parameterized")
      ? "subscription-parameterized-live-audit-summary-v1"
      : "subscription-zero-input-live-audit-summary-v1",
    generatedAt: new Date().toISOString(),
    catalogHash: metadata.catalogHash,
    workbookHash: metadata.workbookHash,
    expectedCount: baseline.size,
    completedCount: latest.size,
    successCount: (statusCounts.PASS || 0) + (statusCounts.PASS_WITH_FALLBACK || 0),
    failureCount: failures.length,
    parsedItemCount: itemCount,
    statusCounts,
    catalogAnomalyCount: catalogAnomalies.length,
    catalogAnomalies,
  };
  fs.writeFileSync(
    path.join(options.outputDir, "summary.json"),
    `${JSON.stringify(summary, null, 2)}\n`,
    "utf8",
  );
  const headers = [
    "inventoryKey", "platformKey", "channelKey", "channelName", "sourceUrl",
    "status", "reasonCode", "statusCode", "errorCode", "message",
  ];
  fs.writeFileSync(
    path.join(options.outputDir, "failures.csv"),
    `${headers.join(",")}\n${failures.map((row) => headers.map((key) => csvCell(row[key])).join(",")).join("\n")}\n`,
    "utf8",
  );
  console.log(JSON.stringify(summary, null, 2));
}

function availabilityStatus(target, result) {
  const sourceUrl = text(target?.sourceUrl);
  const localRssHub = /^https?:\/\/(?:127\.0\.0\.1|localhost):120\d\//u.test(sourceUrl);
  if (text(result?.status) === "NETWORK_RESTRICTED" && localRssHub) {
    return {
      lifecycleStatus: "paused",
      validationStatus: "UPSTREAM_UNAVAILABLE",
      reasonCode: "rsshub_route_timeout",
      validationEnvironment: text(result.validationEnvironment) || "production-fetch-runtime-v1",
      validatedAt: text(result.completedAt) || new Date().toISOString(),
      statusCode: Number(result.statusCode || 0),
      message: text(result.message),
    };
  }
  const lifecycleByStatus = {
    NETWORK_RESTRICTED: "restricted",
    ANTI_BOT_RESTRICTED: "restricted",
    REQUIRES_AUTH: "restricted",
    COMPLIANCE_BLOCKED: "restricted",
    UPSTREAM_UNAVAILABLE: "paused",
    UPSTREAM_EMPTY: "paused",
    REQUIRES_CONFIGURATION: "paused",
    COLLECTOR_DEFECT: "paused",
    UNSUPPORTED: "paused",
    REFERENCE_OBSOLETE: "disabled",
  };
  const lifecycleStatus = lifecycleByStatus[text(result?.status)];
  if (!lifecycleStatus) return null;
  return {
    lifecycleStatus,
    validationStatus: text(result.status),
    reasonCode: text(result.reasonCode) || "live_probe_failed",
    validationEnvironment: text(result.validationEnvironment) || "production-fetch-runtime-v1",
    validatedAt: text(result.completedAt) || new Date().toISOString(),
    statusCode: Number(result.statusCode || 0),
    message: text(result.message),
  };
}

function availabilityRecovery(result) {
  const validationStatus = text(result?.status);
  if (validationStatus !== "PASS" && validationStatus !== "PASS_WITH_FALLBACK") {
    return null;
  }
  return {
    validationStatus,
    reasonCode: text(result.reasonCode) || "live_probe_recovered",
    validationEnvironment: text(result.validationEnvironment) || "production-fetch-runtime-v1",
    validatedAt: text(result.completedAt) || new Date().toISOString(),
    itemCount: Number(result.itemCount || 0),
  };
}

function readAuditResults(directory) {
  const metadata = JSON.parse(fs.readFileSync(path.join(directory, "metadata.json"), "utf8"));
  const baseline = new Map(readJsonLines(path.join(directory, "baseline.jsonl"))
    .map((target) => [target.inventoryKey, target]));
  return readJsonLines(path.join(directory, "live-probe-results.jsonl"))
    .filter((result) => result.workbookHash === metadata.workbookHash)
    .map((result) => ({
      target: baseline.get(result.inventoryKey),
      result,
    }))
    .filter((entry) => entry.target);
}

function buildAvailabilityOverrides(options) {
  if (!options.sourceDir || !options.retryDir) {
    throw new Error("govern requires --source-dir and --retry-dir");
  }
  const current = loadChannelAvailabilityOverrides(availabilityOverridesPath);
  const sourceRepairs = { ...(current.sourceRepairs || {}) };
  const statusOverrides = { ...(current.statusOverrides || {}) };
  const validatedRecoveries = { ...(current.validatedRecoveries || {}) };
  const sourceAudits = [...(current.sourceAudits || [])];
  for (const directory of [options.sourceDir, options.retryDir]) {
    const metadata = JSON.parse(fs.readFileSync(path.join(directory, "metadata.json"), "utf8"));
    const sourceAudit = {
      provider: metadata.provider,
      catalogHash: metadata.catalogHash,
      workbookHash: metadata.workbookHash,
      directory: path.basename(directory),
    };
    if (!sourceAudits.some((audit) => (
      audit.workbookHash === sourceAudit.workbookHash
        && audit.directory === sourceAudit.directory
    ))) {
      sourceAudits.push(sourceAudit);
    }
    for (const { target, result } of readAuditResults(directory)) {
      const recovery = availabilityRecovery(result);
      if (recovery) {
        delete statusOverrides[target.channelKey];
        if (sourceRepairs[target.channelKey]) {
          sourceRepairs[target.channelKey] = {
            ...sourceRepairs[target.channelKey],
            validationStatus: recovery.validationStatus,
            reasonCode: recovery.reasonCode,
            validationEnvironment: recovery.validationEnvironment,
            validatedAt: recovery.validatedAt,
          };
        }
        validatedRecoveries[target.channelKey] = {
          channelId: Number(text(target.inventoryKey).replace(/^CHANNEL:/u, "")),
          platformKey: target.platformKey,
          sourceUrl: target.sourceUrl,
          ...recovery,
        };
        continue;
      }
      const status = availabilityStatus(target, result);
      if (!status) continue;
      if (text(current.sourceRepairs?.[target.channelKey]?.validationStatus).startsWith("PASS")) {
        continue;
      }
      delete validatedRecoveries[target.channelKey];
      statusOverrides[target.channelKey] = {
        channelId: Number(text(target.inventoryKey).replace(/^CHANNEL:/u, "")),
        platformKey: target.platformKey,
        sourceUrl: target.sourceUrl,
        ...status,
      };
    }
  }

  // A successful source migration is authoritative. Remove an older failure
  // projection even when the recovery probe was run before the current audit.
  // Keeping both records makes generated SQL and availability counts disagree.
  for (const channelKey of Object.keys(sourceRepairs)) {
    if (text(sourceRepairs[channelKey].validationStatus).startsWith("PASS")) {
      delete statusOverrides[channelKey];
    }
  }
  for (const channelKey of Object.keys(validatedRecoveries)) {
    if (text(validatedRecoveries[channelKey].validationStatus).startsWith("PASS")) {
      delete statusOverrides[channelKey];
    }
  }
  const output = {
    schemaVersion: "hotspot-channel-availability-overrides-v1",
    generatedAt: new Date().toISOString(),
    sourceAudits,
    sourceRepairs,
    validatedRecoveries: Object.fromEntries(
      Object.entries(validatedRecoveries).sort(([left], [right]) => left.localeCompare(right)),
    ),
    statusOverrides: Object.fromEntries(
      Object.entries(statusOverrides).sort(([left], [right]) => left.localeCompare(right)),
    ),
  };
  fs.mkdirSync(path.dirname(availabilityOverridesPath), { recursive: true });
  fs.writeFileSync(availabilityOverridesPath, `${JSON.stringify(output, null, 2)}\n`, "utf8");
  console.log(JSON.stringify({
    outputPath: availabilityOverridesPath,
    sourceRepairCount: Object.keys(output.sourceRepairs).length,
    validatedRecoveryCount: Object.keys(output.validatedRecoveries).length,
    statusOverrideCount: Object.keys(output.statusOverrides).length,
    lifecycleCounts: Object.values(output.statusOverrides).reduce((counts, status) => ({
      ...counts,
      [status.lifecycleStatus]: (counts[status.lifecycleStatus] || 0) + 1,
    }), {}),
  }, null, 2));
}

const options = parseArgs(process.argv.slice(2));
if (options.command === "prepare") prepare(options);
else if (options.command === "prepare-parameterized") prepareParameterized(options);
else if (options.command === "reuse") reuseResults(options);
else if (options.command === "reuse-identical") reuseResults(options, true);
else if (options.command === "publish-rss-bridge") publishRssBridgeValidation(options);
else if (options.command === "publish-parameterized") publishParameterizedValidation(options);
else if (options.command === "recheck") prepareStatusRecheck(options);
else if (options.command === "retry") prepareRetry(options);
else if (options.command === "merge") mergeRetry(options);
else if (options.command === "summarize") summarize(options);
else if (options.command === "govern") buildAvailabilityOverrides(options);
else throw new Error(`unsupported command: ${options.command}`);
