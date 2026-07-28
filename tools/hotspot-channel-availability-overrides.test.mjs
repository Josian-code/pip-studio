import assert from "node:assert/strict";
import fs from "node:fs";
import os from "node:os";
import path from "node:path";
import test from "node:test";

import { applyChannelAvailabilityOverrides } from "./hotspot-channel-availability-overrides.mjs";

function catalog() {
  return {
    channels: [{
      f_id: 1,
      f_channel_key: "channel-a",
      f_source_url: "https://example.com/old.xml",
      f_source_url_hash: "old-source-hash",
      f_config_hash: "old-config-hash",
      f_config_json: { feedUrl: "https://example.com/old.xml" },
      f_compliance_json: { reasonCode: "old" },
      f_followable: true,
      f_collect_policy: "on_follow",
      f_hotlist_enabled: false,
      f_lifecycle_status: "active",
    }],
  };
}

function withOverrides(payload, callback) {
  const directory = fs.mkdtempSync(path.join(os.tmpdir(), "hotspot-availability-"));
  const filePath = path.join(directory, "overrides.json");
  fs.writeFileSync(filePath, JSON.stringify(payload), "utf8");
  return callback(filePath);
}

test("repairs a feed URL without duplicating the channel", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {
    "channel-a": {
      channelId: 1,
      sourceUrl: "https://example.com/new.xml",
      previousSourceUrl: "https://example.com/old.xml",
      validatedAt: "2026-07-24T00:00:00Z",
    },
  },
  validatedRecoveries: {},
  statusOverrides: {},
}, (filePath) => {
  const result = applyChannelAvailabilityOverrides(catalog(), filePath);
  assert.equal(result.channels.length, 1);
  assert.equal(result.channels[0].f_source_url, "https://example.com/new.xml");
  assert.equal(result.channels[0].f_config_json.feedUrl, "https://example.com/new.xml");
  assert.equal(result.channels[0].f_compliance_json.validationStatus, "PASS");
}));

test("replaces a stale parser contract while preserving the channel identity", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {
    "channel-a": {
      channelId: 1,
      sourceUrl: "https://example.com/hot",
      sourceKind: "html",
      collectMode: "html",
      adapterCode: "generic_html",
      configJson: {
        pageUrl: "https://example.com/hot",
        itemSelector: "main a[href]",
      },
      validatedAt: "2026-07-28T00:00:00Z",
    },
  },
  validatedRecoveries: {},
  statusOverrides: {},
}, (filePath) => {
  const result = applyChannelAvailabilityOverrides(catalog(), filePath);
  assert.equal(result.channels.length, 1);
  assert.equal(result.channels[0].f_source_url, "https://example.com/hot");
  assert.equal(result.channels[0].f_source_kind, "html");
  assert.equal(result.channels[0].f_collect_mode, "html");
  assert.equal(result.channels[0].f_adapter_code, "generic_html");
  assert.deepEqual(result.channels[0].f_config_json, {
    pageUrl: "https://example.com/hot",
    itemSelector: "main a[href]",
  });
}));

test("keeps an unavailable channel but removes it from direct following", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {},
  validatedRecoveries: {},
  statusOverrides: {
    "channel-a": {
      channelId: 1,
      lifecycleStatus: "restricted",
      validationStatus: "NETWORK_RESTRICTED",
      reasonCode: "network_unreachable",
      validatedAt: "2026-07-24T00:00:00Z",
    },
  },
}, (filePath) => {
  const result = applyChannelAvailabilityOverrides(catalog(), filePath);
  assert.equal(result.channels.length, 1);
  assert.equal(result.channels[0].f_lifecycle_status, "restricted");
  assert.equal(result.channels[0].f_followable, false);
  assert.equal(result.channels[0].f_collect_policy, "manual");
  assert.equal(result.channels[0].f_compliance_json.validationStatus, "NETWORK_RESTRICTED");
}));

test("keeps an executable hotlist active when availability evidence is temporarily restricted", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {},
  validatedRecoveries: {},
  statusOverrides: {
    "channel-a": {
      channelId: 1,
      lifecycleStatus: "restricted",
      validationStatus: "NETWORK_RESTRICTED",
      reasonCode: "network_unreachable",
      validatedAt: "2026-07-24T00:00:00Z",
    },
  },
}, (filePath) => {
  const source = catalog();
  source.channels[0] = {
    ...source.channels[0],
    f_entry_type: "executable_channel",
    f_config_status: "ready",
    f_compliance_status: "allowed",
    f_hotlist_enabled: true,
    f_manual_required: true,
    f_manual_required_reason: "network_unreachable",
  };

  const result = applyChannelAvailabilityOverrides(source, filePath);

  assert.equal(result.channels[0].f_lifecycle_status, "active");
  assert.equal(result.channels[0].f_collect_policy, "always");
  assert.equal(result.channels[0].f_manual_required, false);
  assert.equal(result.channels[0].f_manual_required_reason, "none");
  assert.equal(result.channels[0].f_compliance_json.validationStatus, "NETWORK_RESTRICTED");
}));

test("restores a live-probe recovery to the direct subscription catalog", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {},
  validatedRecoveries: {
    "channel-a": {
      channelId: 1,
      validationStatus: "PASS",
      reasonCode: "items_parsed",
      validatedAt: "2026-07-25T00:00:00Z",
    },
  },
  statusOverrides: {
    "channel-a": {
      channelId: 1,
      lifecycleStatus: "restricted",
      validationStatus: "NETWORK_RESTRICTED",
      reasonCode: "network_unreachable",
      validatedAt: "2026-07-24T00:00:00Z",
    },
  },
}, (filePath) => {
  const result = applyChannelAvailabilityOverrides(catalog(), filePath);
  assert.equal(result.channels[0].f_lifecycle_status, "active");
  assert.equal(result.channels[0].f_followable, true);
  assert.equal(result.channels[0].f_collect_policy, "on_follow");
  assert.equal(result.channels[0].f_compliance_json.validationStatus, "PASS");
  assert.equal(result.channels[0].f_compliance_json.reasonCode, "items_parsed");
}));

test("keeps a recovered hotlist channel on active collection without a follower", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {},
  validatedRecoveries: {
    "channel-a": {
      channelId: 1,
      validationStatus: "PASS",
      reasonCode: "items_parsed",
      validatedAt: "2026-07-28T00:00:00Z",
    },
  },
  statusOverrides: {},
}, (filePath) => {
  const source = catalog();
  source.channels[0].f_hotlist_enabled = true;
  const result = applyChannelAvailabilityOverrides(source, filePath);
  assert.equal(result.channels[0].f_lifecycle_status, "active");
  assert.equal(result.channels[0].f_followable, true);
  assert.equal(result.channels[0].f_collect_policy, "always");
}));

test("normalizes stale dual-capability hotlist policy even without an override", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {},
  validatedRecoveries: {},
  statusOverrides: {},
}, (filePath) => {
  const source = catalog();
  source.channels[0].f_hotlist_enabled = true;
  source.channels[0].f_subscription_enabled = true;
  source.channels[0].f_channel_description = "由 RSSHub 路由目录提供，用户订阅后按需采集。";
  const result = applyChannelAvailabilityOverrides(source, filePath);
  assert.equal(result.channels[0].f_collect_policy, "always");
  assert.equal(
    result.channels[0].f_channel_description,
    "由 RSSHub 路由目录提供的公开热榜，系统定时采集并支持用户订阅。",
  );
}));

test("a production-verified URL repair supersedes stale failure evidence", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {
    "channel-a": {
      channelId: 1,
      sourceUrl: "https://example.com/new.xml",
      validationStatus: "PASS",
      validatedAt: "2026-07-24T01:00:00Z",
    },
  },
  validatedRecoveries: {},
  statusOverrides: {
    "channel-a": {
      channelId: 1,
      lifecycleStatus: "disabled",
      validationStatus: "REFERENCE_OBSOLETE",
      reasonCode: "http_404",
      validatedAt: "2026-07-24T00:00:00Z",
    },
  },
}, (filePath) => {
  const result = applyChannelAvailabilityOverrides(catalog(), filePath);
  assert.equal(result.channels[0].f_lifecycle_status, "active");
  assert.equal(result.channels[0].f_followable, true);
  assert.equal(result.channels[0].f_compliance_json.validationStatus, "PASS");
}));

test("repairs an RSSHub route while retaining one channel identity", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {
    "channel-a": {
      channelId: 1,
      route: "/cctv/tv/lm/xwlb",
      channelName: "新闻联播",
      validationStatus: "PASS",
      validatedAt: "2026-07-24T02:00:00Z",
    },
  },
  validatedRecoveries: {},
  statusOverrides: {},
}, (filePath) => {
  const source = catalog();
  source.channels[0].f_config_json = {
    providerType: "rsshub",
    route: "/cctv/tv/Im/xwlb",
    rsshubCatalog: { sourceUrl: "rsshub://cctv/tv/Im/xwlb" },
  };
  const result = applyChannelAvailabilityOverrides(source, filePath);
  assert.equal(result.channels.length, 1);
  assert.equal(result.channels[0].f_config_json.route, "/cctv/tv/lm/xwlb");
  assert.equal(result.channels[0].f_channel_name, "新闻联播");
}));

test("replaces a failed RSSHub route with a native feed", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {
    "channel-a": {
      channelId: 1,
      sourceUrl: "https://example.com/feed.xml",
      providerType: "direct",
      validationStatus: "PASS",
      validatedAt: "2026-07-24T03:00:00Z",
    },
  },
  validatedRecoveries: {},
  statusOverrides: {},
}, (filePath) => {
  const source = catalog();
  source.channels[0].f_config_json = {
    providerType: "rsshub",
    route: "/example/blog",
    routeTemplate: "/example/:category",
    requiresInstantiation: false,
  };
  source.channels[0].f_template_channel_id = 2;
  const result = applyChannelAvailabilityOverrides(source, filePath);
  assert.equal(result.channels[0].f_config_json.providerType, "direct");
  assert.equal(result.channels[0].f_config_json.route, undefined);
  assert.equal(result.channels[0].f_template_channel_id, null);
}));

test("applies a bounded response budget without restoring an unverified channel", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {
    "channel-a": {
      channelId: 1,
      sourceUrl: "https://example.com/large-feed.xml",
      maxResponseBytes: 24 * 1024 * 1024,
      validationStatus: "PENDING_RECHECK",
      validatedAt: "2026-07-25T00:00:00Z",
    },
  },
  validatedRecoveries: {},
  statusOverrides: {
    "channel-a": {
      channelId: 1,
      lifecycleStatus: "paused",
      validationStatus: "UPSTREAM_UNAVAILABLE",
      reasonCode: "response_too_large",
      validatedAt: "2026-07-24T00:00:00Z",
    },
  },
}, (filePath) => {
  const result = applyChannelAvailabilityOverrides(catalog(), filePath);
  assert.equal(result.channels[0].f_config_json.maxResponseBytes, 24 * 1024 * 1024);
  assert.equal(result.channels[0].f_lifecycle_status, "paused");
  assert.equal(result.channels[0].f_followable, false);
}));

test("applies allowlisted public request headers to a repaired feed", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {
    "channel-a": {
      channelId: 1,
      sourceUrl: "https://example.com/feed.xml",
      headers: {
        "User-Agent": "Pip-Studio/1.0",
        "Accept-Language": "zh-CN",
      },
      validationStatus: "PASS",
      validatedAt: "2026-07-25T01:00:00Z",
    },
  },
  validatedRecoveries: {},
  statusOverrides: {},
}, (filePath) => {
  const result = applyChannelAvailabilityOverrides(catalog(), filePath);
  assert.deepEqual(result.channels[0].f_config_json.headers, {
    "User-Agent": "Pip-Studio/1.0",
    "Accept-Language": "zh-CN",
  });
}));

test("keeps a pending recheck unavailable until production validation passes", () => withOverrides({
  schemaVersion: "hotspot-channel-availability-overrides-v1",
  sourceRepairs: {
    "channel-a": {
      channelId: 1,
      sourceUrl: "https://example.com/feed.xml",
      headers: { "User-Agent": "Pip-Studio/1.0" },
      validationStatus: "PENDING_RECHECK",
      validatedAt: "2026-07-25T02:00:00Z",
    },
  },
  validatedRecoveries: {},
  statusOverrides: {
    "channel-a": {
      channelId: 1,
      lifecycleStatus: "restricted",
      validationStatus: "ANTI_BOT_RESTRICTED",
      reasonCode: "http_403",
      validatedAt: "2026-07-25T01:00:00Z",
    },
  },
}, (filePath) => {
  const result = applyChannelAvailabilityOverrides(catalog(), filePath);
  assert.equal(result.channels[0].f_lifecycle_status, "restricted");
  assert.equal(result.channels[0].f_followable, false);
  assert.equal(result.channels[0].f_config_json.headers["User-Agent"], "Pip-Studio/1.0");
}));
