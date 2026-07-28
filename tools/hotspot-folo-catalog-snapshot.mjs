import fs from "node:fs";
import path from "node:path";
import { fileURLToPath } from "node:url";

const rootDir = path.resolve(path.dirname(fileURLToPath(import.meta.url)), "..");
const defaultFoloRoot = "/Users/burningice/Desktop/热点/Folo-desktop-v1.10.0";
const foloRoot = process.env.FOLO_REFERENCE_ROOT || defaultFoloRoot;
const trendingPath = process.env.FOLO_TRENDING_SNAPSHOT || "/tmp/folo-trending.json";
const outputPath = path.join(
  rootDir,
  "docs/product-planning/data/hotspot-reference-coverage/folo-channel-catalog.snapshot.json",
);

const sourceFiles = [
  {
    key: "onboarding-zh",
    path: path.join(foloRoot, "apps/mobile/src/modules/onboarding/feeds.json"),
  },
  {
    key: "onboarding-en",
    path: path.join(foloRoot, "apps/mobile/src/modules/onboarding/feeds-english.json"),
  },
  {
    key: "trending",
    path: trendingPath,
  },
];

function text(value) {
  return String(value ?? "").trim();
}

function rows(source) {
  if (Array.isArray(source)) return source;
  return Array.isArray(source?.data) ? source.data : [];
}

function normalizeEntry(raw, sourceKey) {
  const feed = raw?.feed || raw || {};
  const url = text(feed.url);
  if (!url) return null;
  return {
    url,
    title: text(feed.title),
    description: text(feed.description),
    siteUrl: text(feed.siteUrl),
    image: text(feed.image),
    language: text(feed.language),
    view: Number(raw?.view ?? feed.view ?? 0),
    sourceKeys: [sourceKey],
    foloFeedIds: [text(feed.feedId || feed.id || raw?.feedId)].filter(Boolean),
    analytics: raw?.analytics && typeof raw.analytics === "object"
      ? {
        updatesPerWeek: Number(raw.analytics.updatesPerWeek || 0),
        subscriptionCount: Number(raw.analytics.subscriptionCount || 0),
        activeSubscriptionCount: Number(raw.analytics.activeSubscriptionCount || 0),
      }
      : null,
  };
}

function mergeEntry(target, source) {
  target.title ||= source.title;
  target.description ||= source.description;
  target.siteUrl ||= source.siteUrl;
  target.image ||= source.image;
  target.language ||= source.language;
  target.view = target.view || source.view;
  target.sourceKeys = [...new Set([...target.sourceKeys, ...source.sourceKeys])].sort();
  target.foloFeedIds = [...new Set([...target.foloFeedIds, ...source.foloFeedIds])].sort();
  if (!target.analytics && source.analytics) {
    target.analytics = source.analytics;
  }
  return target;
}

for (const sourceFile of sourceFiles) {
  if (!fs.existsSync(sourceFile.path)) {
    throw new Error(`Folo source file not found: ${sourceFile.path}`);
  }
}

const entriesByUrl = new Map();
const sourceSummary = {};
for (const sourceFile of sourceFiles) {
  const source = JSON.parse(fs.readFileSync(sourceFile.path, "utf8"));
  const sourceRows = rows(source);
  sourceSummary[sourceFile.key] = sourceRows.length;
  for (const raw of sourceRows) {
    const entry = normalizeEntry(raw, sourceFile.key);
    if (!entry) continue;
    const existing = entriesByUrl.get(entry.url);
    entriesByUrl.set(entry.url, existing ? mergeEntry(existing, entry) : entry);
  }
}

const entries = [...entriesByUrl.values()].sort((left, right) => (
  left.url.localeCompare(right.url)
));
const snapshot = {
  schemaVersion: "folo-channel-catalog-v1",
  snapshotDate: "2026-07-18",
  sourceVersion: "Folo desktop v1.10.0",
  sourceSummary,
  summary: {
    entries: entries.length,
    rsshub: entries.filter((entry) => entry.url.startsWith("rsshub://")).length,
    directFeed: entries.filter((entry) => /^https?:\/\//iu.test(entry.url)).length,
    internal: entries.filter((entry) => (
      !entry.url.startsWith("rsshub://") && !/^https?:\/\//iu.test(entry.url)
    )).length,
  },
  entries,
};

fs.writeFileSync(outputPath, `${JSON.stringify(snapshot, null, 2)}\n`);
console.log(JSON.stringify({
  outputPath,
  ...snapshot.summary,
}, null, 2));
