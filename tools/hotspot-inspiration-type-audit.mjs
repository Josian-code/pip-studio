import fs from "node:fs";
import path from "node:path";
import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";

import {
  classifyRecommendedInspirationType,
} from "./hotspot-inspiration-type-classifier.mjs";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const catalogPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/canonical-channel-catalog.json",
);
const detailLimit = Number.parseInt(process.env.HOTSPOT_TYPE_AUDIT_DETAIL_LIMIT || "80", 10);
const compareDatabase = process.argv.includes("--database");

function increment(target, key) {
  target[key] = (target[key] || 0) + 1;
}

function databaseTypes() {
  if (!compareDatabase) return new Map();
  const sql = `
    SELECT COALESCE(jsonb_agg(jsonb_build_object(
      'channelKey', f_channel_key,
      'recommendedType', f_recommended_inspiration_type
    )), '[]'::jsonb)::text
    FROM tb_inspiration_channel
    WHERE f_deleted = 0
      AND f_source_scope = 'system'
      AND f_subscription_enabled = true
  `;
  const output = execFileSync("docker", [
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
  ], { encoding: "utf8", maxBuffer: 64 * 1024 * 1024 }).trim();
  return new Map(JSON.parse(output || "[]").map((row) => [
    row.channelKey,
    row.recommendedType,
  ]));
}

const catalog = JSON.parse(fs.readFileSync(catalogPath, "utf8"));
const platformsById = new Map(
  catalog.platforms.map((platform) => [String(platform.f_id), platform]),
);
const distribution = {};
const confidence = {};
const reasons = {};
const details = [];
const currentTypes = databaseTypes();
const changePairs = {};
const changedPlatforms = {};
const changes = [];

for (const channel of catalog.channels) {
  if (!channel.f_subscription_enabled) continue;
  const platform = platformsById.get(String(channel.f_platform_id));
  const classified = classifyRecommendedInspirationType(channel, platform);
  increment(distribution, classified.type);
  increment(confidence, classified.confidence);
  increment(reasons, classified.reason);
  const currentType = currentTypes.get(channel.f_channel_key);
  if (currentType && currentType !== classified.type) {
    increment(changePairs, `${currentType}->${classified.type}`);
    increment(changedPlatforms, platform?.f_platform_key || "unknown");
    if (changes.length < detailLimit) {
      changes.push({
        channelKey: channel.f_channel_key,
        channelName: channel.f_channel_name,
        platformKey: platform?.f_platform_key || "unknown",
        currentType,
        recommendedType: classified.type,
        reason: classified.reason,
      });
    }
  }
  if (details.length < detailLimit && classified.type !== "article") {
    details.push({
      channelKey: channel.f_channel_key,
      channelName: channel.f_channel_name,
      platformKey: platform?.f_platform_key || "unknown",
      recommendedType: classified.type,
      reason: classified.reason,
    });
  }
}

console.log(JSON.stringify({
  subscribableChannelCount: Object.values(distribution).reduce((sum, count) => sum + count, 0),
  distribution,
  confidence,
  reasons: Object.fromEntries(
    Object.entries(reasons).sort((left, right) => right[1] - left[1]),
  ),
  databaseComparison: compareDatabase ? {
    databaseChannelCount: currentTypes.size,
    changedCount: Object.values(changePairs).reduce((sum, count) => sum + count, 0),
    changePairs,
    changedPlatforms: Object.fromEntries(
      Object.entries(changedPlatforms).sort((left, right) => right[1] - left[1]),
    ),
    samples: changes,
  } : null,
  nonArticleSamples: details,
}, null, 2));
