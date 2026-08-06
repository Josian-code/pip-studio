import { defaultPagination } from "@/entities/inspiration";
import type { InspirationChannel, InspirationIdea, InspirationRecord } from "@/entities/inspiration";
import type { RouteLocationRaw } from "vue-router";

import type { IdeasState } from "../types";

export const HOTSPOT_PAGE_SIZE = 30;

export type RuntimeHotspotId = string | number;

export interface RouterLike {
  push?: ((to: RouteLocationRaw) => unknown) | undefined;
  replace?: ((to: RouteLocationRaw) => unknown) | undefined;
}

export interface NotifyLike {
  error: (message: string) => void;
  info: (message: string) => void;
}

export interface IdeasPageRuntimeOptions {
  initialChannelId?: string | number | undefined;
  initialChannelKey?: string | undefined;
  initialPlatformId?: string | number | undefined;
  initialPlatformKey?: string | undefined;
  router?: RouterLike | undefined;
  notify?: NotifyLike | undefined;
}

export interface IdeasRouteFilters {
  channelId?: string | number | undefined;
  channelKey?: string | undefined;
  platformId?: string | number | undefined;
  platformKey?: string | undefined;
}

export interface IdeasFilterOption {
  count?: number | undefined;
  key: string;
  label: string;
  platformLogoUrl?: string | undefined;
}

export interface IdeasChannelOption extends IdeasFilterOption {
  channelId?: string | number | undefined;
  enabled?: boolean | undefined;
  platformId?: string | number | undefined;
  platformKey?: string | undefined;
  platformLogoUrl?: string | undefined;
  platformName?: string | undefined;
  primaryHotlist?: boolean | undefined;
  region?: string | undefined;
  scope?: "all" | "platform" | "channel" | undefined;
  status?: string | undefined;
}

export interface IdeasDashboardStat {
  label: string;
  value: string;
}

export const fallbackNotify: NotifyLike = {
  error: () => {},
  info: () => {},
};

export function isRecord(value: unknown): value is InspirationRecord {
  return value !== null && typeof value === "object";
}

export function asRecord(value: unknown): InspirationRecord {
  return isRecord(value) ? value : {};
}

export function asInspirationIdeas(value: unknown): InspirationIdea[] {
  return Array.isArray(value) ? (value as InspirationIdea[]) : [];
}

export function asInspirationChannels(value: unknown): InspirationChannel[] {
  return Array.isArray(value) ? (value as InspirationChannel[]) : [];
}

export function asRecordArray(value: unknown): InspirationRecord[] {
  return Array.isArray(value) ? value.filter(isRecord).map((item) => ({ ...item })) : [];
}

export function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

export function getErrorMessage(error: unknown, fallback: string) {
  if (!isRecord(error)) return fallback;
  const data = asRecord(error["data"]);
  const payload = asRecord(error["payload"]);
  const payloadData = asRecord(payload["data"]);
  const candidates = [
    error["message"],
    error["errorMessage"],
    data["message"],
    data["errorMessage"],
    payload["message"],
    payloadData["message"],
    payloadData["errorMessage"],
  ]
    .map((item) => String(item || "").trim())
    .filter(Boolean);
  const specific = candidates.find((item) => item !== "未知错误") || candidates[0] || "";
  if (!specific) return fallback;
  if (specific === fallback || specific.startsWith(`${fallback}：`)) return specific;
  return `${fallback}：${specific}`;
}

export function cleanId(value: unknown): RuntimeHotspotId | undefined {
  if (value === null || value === undefined) return undefined;
  const text = String(value).trim();
  return text ? (value as RuntimeHotspotId) : undefined;
}

export function idMatches(left: unknown, right: unknown): boolean {
  const leftId = cleanId(left);
  const rightId = cleanId(right);
  return leftId !== undefined && rightId !== undefined && String(leftId) === String(rightId);
}

export function hotspotIdentity(source: InspirationIdea | undefined) {
  return {
    channelKey: String(source?.channelKey || "").trim(),
    hotspotKey: String(source?.["hotspotKey"] || "").trim(),
    itemId: cleanId(source?.id),
    url: String(source?.url || "").trim(),
  };
}

export function hasHotspotIdentity(identity: ReturnType<typeof hotspotIdentity>) {
  return Boolean(identity.itemId !== undefined || identity.hotspotKey || identity.url);
}

export function hotspotIdentityPayload(identity: ReturnType<typeof hotspotIdentity>) {
  const payload: {
    channelKey?: string | undefined;
    hotspotKey?: string | undefined;
    itemId?: RuntimeHotspotId | undefined;
    url?: string | undefined;
  } = {};
  if (identity.channelKey) payload.channelKey = identity.channelKey;
  if (identity.itemId !== undefined) payload.itemId = identity.itemId;
  if (identity.hotspotKey) payload.hotspotKey = identity.hotspotKey;
  if (identity.url && identity.itemId === undefined && !identity.hotspotKey) payload.url = identity.url;
  return payload;
}

export function createIdeasState(): IdeasState {
  return {
    loading: true,
    loadingMore: false,
    shuffling: false,
    filling: false,
    error: "",
    items: [],
    channels: [],
    industries: [],
    pagination: defaultPagination(HOTSPOT_PAGE_SIZE),
    hotspotCacheStatus: "",
    hotspotFetchedAt: "",
    hotspotPartial: false,
    hotspotStaleAt: "",
    hotspotFailedChannels: [],
    hotspotRefreshRecommended: false,
    hotspotRefreshLoading: false,
    hotspotNextRefreshAt: "",
    hotspotRateLimited: false,
    hotspotCooldownSeconds: 0,
    hotspotRetryAfterAt: "",
    hotspotChannelHealthSummary: {},
    hotspotLastRefreshSummary: {},
    hotspotDetailOpen: false,
    hotspotDetailLoading: false,
    hotspotDetailError: "",
    hotspotDetail: null,
    hotspotSourceContentLoading: false,
    hotspotSourceDetail: null,
    hotspotSourceError: "",
    hotspotSourceItemId: undefined,
    hotspotSourceLoading: false,
    hotspotArticlePreviewLoading: false,
    hotspotArticlePreviewError: "",
    hotspotArticlePreview: null,
    hotspotTrendLoading: false,
    hotspotTrendError: "",
    hotspotTrend: null,
    hotspotExpansionLoading: false,
    hotspotExpansionError: "",
    hotspotExpansions: [],
    hotspotExpansionGenerating: false,
    hotspotExpansionSelecting: false,
  };
}
