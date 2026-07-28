import type { AdminHotspotChannel } from "../api";

export type HotspotAdminPlatformCard = {
  platformKey: string;
  platformName: string;
  region: string;
  language: string;
  channelTypes: string[];
  defaultIndustries: string[];
  channelCount: number;
  enabledCount: number;
  degradedCount: number;
  restrictedCount: number;
  requiresAuthCount: number;
  disabledCount: number;
  collectableCount: number;
  openRiskCount: number;
  highestRiskLevel: string;
  healthStatus: string;
  qualityScore: number | null;
  qualityLevel: string;
  lastRunFinishedTime: string;
  fetchedCount: number;
  insertedCount: number;
  updatedCount: number;
};

type PlatformDraft = HotspotAdminPlatformCard & {
  qualityScoreTotal: number;
  qualityScoreCount: number;
  channelKeys: Set<string>;
};

const HEALTH_RANK: Record<string, number> = {
  healthy: 1,
  unknown: 2,
  degraded: 3,
  failed: 4,
};

const QUALITY_RANK: Record<string, number> = {
  excellent: 1,
  stable: 2,
  pending: 3,
  warning: 4,
  risk: 5,
  blocked: 6,
  disabled: 7,
};

const RISK_RANK: Record<string, number> = {
  low: 1,
  medium: 2,
  high: 3,
  blocked: 4,
};

function text(value: unknown): string {
  return String(value || "").trim();
}

function numberValue(value: unknown): number {
  const result = Number(value || 0);
  return Number.isFinite(result) ? result : 0;
}

function addUnique(values: string[], value: unknown) {
  const nextValue = text(value);
  if (nextValue && !values.includes(nextValue)) {
    values.push(nextValue);
  }
}

function worseStatus(current: string, next: unknown, rankMap: Record<string, number>) {
  const nextValue = text(next);
  if (!nextValue) return current;
  if (!current) return nextValue;
  return (rankMap[nextValue] || 0) > (rankMap[current] || 0) ? nextValue : current;
}

function platformKeyOf(channel: AdminHotspotChannel) {
  return text(channel.platformKey) || text(channel.platformName) || text(channel.channelKey) || "unknown";
}

function createDraft(channel: AdminHotspotChannel): PlatformDraft {
  const platformKey = platformKeyOf(channel);
  return {
    collectableCount: 0,
    defaultIndustries: [],
    degradedCount: 0,
    disabledCount: 0,
    enabledCount: 0,
    fetchedCount: 0,
    healthStatus: "",
    highestRiskLevel: "",
    insertedCount: 0,
    language: "",
    lastRunFinishedTime: "",
    openRiskCount: 0,
    platformKey,
    platformName: text(channel.platformName) || platformKey,
    qualityLevel: "",
    qualityScore: null,
    qualityScoreCount: 0,
    qualityScoreTotal: 0,
    region: "",
    requiresAuthCount: 0,
    restrictedCount: 0,
    channelCount: 0,
    channelKeys: new Set<string>(),
    channelTypes: [],
    updatedCount: 0,
  };
}

function applyQualityScore(draft: PlatformDraft, score: unknown) {
  const nextScore = Number(score);
  if (!Number.isFinite(nextScore)) return;
  draft.qualityScoreTotal += nextScore;
  draft.qualityScoreCount += 1;
}

function normalizeRiskLevel(value: unknown) {
  const risk = text(value).toLowerCase();
  if (!risk || ["none", "ok", "safe", "normal"].includes(risk)) return "";
  if (["blocked", "forbidden", "prohibited", "illegal"].includes(risk)) return "blocked";
  if (["high", "critical", "severe"].includes(risk)) return "high";
  if (["medium", "warning", "warn", "restricted"].includes(risk)) return "medium";
  if (["low", "minor"].includes(risk)) return "low";
  return risk;
}

function channelRiskLevel(channel: AdminHotspotChannel) {
  if (channel.legalBlocked) return "blocked";
  return (
    normalizeRiskLevel(channel["highestRiskLevel"]) ||
    normalizeRiskLevel(channel["riskLevel"]) ||
    normalizeRiskLevel(channel.termsRisk) ||
    normalizeRiskLevel(channel.licenseRisk) ||
    normalizeRiskLevel(channel.antiBotLevel)
  );
}

function channelOpenRiskCount(channel: AdminHotspotChannel) {
  const explicitCount = Number(channel["openRiskCount"]);
  if (Number.isFinite(explicitCount) && explicitCount > 0) return explicitCount;
  const riskLevel = channelRiskLevel(channel);
  const status = text(channel.status);
  const blockedByPolicy = Boolean(channel.legalBlocked) || channel.collectionAllowed === false;
  const restrictedStatus = ["restricted", "requires_auth", "blocked"].includes(status);
  return blockedByPolicy || restrictedStatus || (RISK_RANK[riskLevel] || 0) >= (RISK_RANK["medium"] || 0) ? 1 : 0;
}

function applyChannel(draft: PlatformDraft, channel: AdminHotspotChannel) {
  const status = text(channel.status);
  const channelKey = text(channel.channelKey);
  draft.channelCount += 1;
  if (channelKey) draft.channelKeys.add(channelKey);
  if (status === "enabled" || status === "active") draft.enabledCount += 1;
  if (status === "degraded") draft.degradedCount += 1;
  if (status === "restricted") draft.restrictedCount += 1;
  if (status === "requires_auth") draft.requiresAuthCount += 1;
  if (status === "disabled") draft.disabledCount += 1;
  if (channel.collectable || channel.collectionAllowed) draft.collectableCount += 1;
  draft.fetchedCount += numberValue(channel.lastFetchedCount);
  draft.insertedCount += numberValue(channel.lastInsertedCount);
  draft.updatedCount += numberValue(channel.lastUpdatedCount);
  draft.healthStatus = worseStatus(draft.healthStatus, channel.healthStatus, HEALTH_RANK);
  draft.qualityLevel = worseStatus(draft.qualityLevel, channel.qualityLevel, QUALITY_RANK);
  draft.highestRiskLevel = worseStatus(draft.highestRiskLevel, channelRiskLevel(channel), RISK_RANK);
  draft.openRiskCount += channelOpenRiskCount(channel);
  if (text(channel.lastRunFinishedTime) > draft.lastRunFinishedTime) {
    draft.lastRunFinishedTime = text(channel.lastRunFinishedTime);
  }
  if (!draft.region) draft.region = text(channel.region);
  if (!draft.language) draft.language = text(channel.language);
  addUnique(draft.channelTypes, channel.contentType);
  addUnique(draft.channelTypes, channel.mediaType);
  addUnique(draft.channelTypes, channel.collectMode || channel.collectionMode);
  addUnique(draft.defaultIndustries, channel.defaultIndustry);
  applyQualityScore(draft, channel.qualityScore);
}

function finalizeDraft(draft: PlatformDraft): HotspotAdminPlatformCard {
  const qualityScore = draft.qualityScoreCount > 0 ? Math.round(draft.qualityScoreTotal / draft.qualityScoreCount) : null;
  return {
    collectableCount: draft.collectableCount,
    defaultIndustries: draft.defaultIndustries,
    degradedCount: draft.degradedCount,
    disabledCount: draft.disabledCount,
    enabledCount: draft.enabledCount,
    fetchedCount: draft.fetchedCount,
    healthStatus: draft.healthStatus || "unknown",
    highestRiskLevel: draft.highestRiskLevel || "none",
    insertedCount: draft.insertedCount,
    language: draft.language || "-",
    lastRunFinishedTime: draft.lastRunFinishedTime,
    openRiskCount: draft.openRiskCount,
    platformKey: draft.platformKey,
    platformName: draft.platformName,
    qualityLevel: draft.qualityLevel || "pending",
    qualityScore,
    region: draft.region || "-",
    requiresAuthCount: draft.requiresAuthCount,
    restrictedCount: draft.restrictedCount,
    channelCount: draft.channelCount,
    channelTypes: draft.channelTypes,
    updatedCount: draft.updatedCount,
  };
}

export function buildHotspotPlatformCards(channels: AdminHotspotChannel[] = []): HotspotAdminPlatformCard[] {
  const drafts = new Map<string, PlatformDraft>();

  channels.forEach((channel) => {
    const platformKey = platformKeyOf(channel);
    const draft = drafts.get(platformKey) || createDraft(channel);
    drafts.set(platformKey, draft);
    applyChannel(draft, channel);
  });

  return Array.from(drafts.values())
    .map(finalizeDraft)
    .sort((left, right) => {
      const leftRisk = RISK_RANK[left.highestRiskLevel] || 0;
      const rightRisk = RISK_RANK[right.highestRiskLevel] || 0;
      if (leftRisk !== rightRisk) return rightRisk - leftRisk;
      const leftHealth = HEALTH_RANK[left.healthStatus] || 0;
      const rightHealth = HEALTH_RANK[right.healthStatus] || 0;
      if (leftHealth !== rightHealth) return rightHealth - leftHealth;
      return left.platformName.localeCompare(right.platformName);
    });
}
