import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch, type Ref } from "vue";
import type { RouteLocationRaw } from "vue-router";

import {
  defaultPagination,
  ideaCardClass,
  ideaImage,
  inspirationIdeaKey,
  ideaKind,
  ideaMark,
  ideaPath,
  ideaTags,
  ideaTime,
  ideaTitle,
  mergeInspirationIdeas,
  normalizePagination,
} from "@/entities/inspiration";
import type { InspirationChannel, InspirationIdea, InspirationRecord } from "@/entities/inspiration";
import { resolvePlatformLogoUrl } from "@/entities/platform/config/platformLogoAssets";
import {
  fetchHotspotSourceContent,
  generateHotspotExpansion as submitHotspotExpansion,
  getHotspotDetail,
  getHotspotExpansionSession,
  getHotspotFilters,
  getHotspotSourceContentStatus,
  getHotspotSourceDetail,
  getHotspotTrend,
  getHotspots,
  normalizeHotspotArticlePreview,
  normalizeHotspotExpansion,
  normalizeHotspotExpansionCreatePayload,
  normalizeHotspotTrend,
  previewHotspotArticle as requestHotspotArticlePreview,
  selectHotspotExpansion as chooseHotspotExpansion,
} from "../../api";
import type { HotspotArticlePreview, HotspotExpansion } from "../../api";
import { useVisibleAutoRefresh } from "../../../model/useVisibleAutoRefresh";
import type { IdeasPayload, IdeasState } from "../types";

const PAGE_SIZE = 30;
const HOTSPOT_AUTO_REFRESH_FALLBACK_MS = 30_000;
const HOTSPOT_AUTO_REFRESH_MIN_DELAY_MS = 5_000;
const HOTSPOT_AUTO_REFRESH_MAX_DELAY_MS = 5 * 60_000;

const HOTSPOT_SORT_QUERY_VALUE = "heatScore";
const HOTSPOT_SORT_FILTER_KEY = "heat-score";

/**
 * 热点拓展生成后的结果刷新间隔，单位毫秒。
 */
const HOTSPOT_EXPANSION_POLL_INTERVAL_MS = 1600;

/**
 * 热点拓展生成结果最多刷新次数，避免任务异常时前端长期轮询。
 */
const HOTSPOT_EXPANSION_POLL_MAX_ATTEMPTS = 30;

const HOTSPOT_EXPANSION_TERMINAL_STATUSES = new Set([
  "completed",
  "failed",
  "canceled",
  "cancelled",
  "error",
  "rate_limited",
]);
const HOTSPOT_EXPANSION_RUNNING_STATUSES = new Set(["", "queued", "pending", "running", "generating", "processing"]);

/**
 * 后端工作区级热点拓展生成并发保护原因。
 */
const HOTSPOT_EXPANSION_WORKSPACE_BUSY_REASON = "workspace_generation_concurrency";

/**
 * 后端热点拓展额度状态：工作区生成槽位已满。
 */
const HOTSPOT_EXPANSION_BUSY_QUOTA_STATUS = "busy";

/**
 * 将前端可见排序筛选项转换为后端热点查询排序值。
 */
export function hotspotSortQueryValue(value: unknown): string {
  void value;
  return HOTSPOT_SORT_QUERY_VALUE;
}

/**
 * 将后端热点排序值转换为前端可见筛选项。
 */
export function hotspotSortFilterKey(value: unknown): string {
  void value;
  return HOTSPOT_SORT_FILTER_KEY;
}

function hotspotExpansionRateLimitMessage(expansion: HotspotExpansion | null | undefined): string {
  const cooldownSeconds = Number(expansion?.cooldownSeconds || 0);
  const quotaStatus = String(expansion?.quotaStatus || "").trim();
  const rateLimitReason = String(expansion?.context?.["rateLimitReason"] || "").trim();
  if (
    quotaStatus === HOTSPOT_EXPANSION_BUSY_QUOTA_STATUS ||
    rateLimitReason === HOTSPOT_EXPANSION_WORKSPACE_BUSY_REASON
  ) {
    return cooldownSeconds
      ? `当前工作区热点拓展生成任务较多，请 ${cooldownSeconds} 秒后重试`
      : "当前工作区热点拓展生成任务较多，请稍后重试";
  }
  return cooldownSeconds ? `热点拓展过于频繁，请 ${cooldownSeconds} 秒后重试` : "热点拓展过于频繁，请稍后重试";
}

interface RouterLike {
  push?: ((to: RouteLocationRaw) => unknown) | undefined;
  replace?: ((to: RouteLocationRaw) => unknown) | undefined;
}

interface NotifyLike {
  error: (message: string) => void;
  info: (message: string) => void;
}

interface IdeasPageRuntimeOptions {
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

type RuntimeHotspotId = string | number;
type HotspotTrendRankScope = "global" | "channel";

type IdeaColumnItem = {
  item: InspirationIdea;
  index: number;
};

export interface HotspotExpansionGenerateAction {
  angleCount?: number | undefined;
  contentForm?: string | undefined;
  force?: boolean | undefined;
  item: InspirationIdea;
  targetAccountId?: RuntimeHotspotId | undefined;
  targetPlatformKey?: string | undefined;
}

export interface HotspotExpansionSelectAction {
  sessionId: string;
  sessionItemId: RuntimeHotspotId;
}

export interface HotspotArticleReferenceAction {
  item?: InspirationIdea | undefined;
  selectedExpansionId?: RuntimeHotspotId | undefined;
  selectedExpansionItemId?: RuntimeHotspotId | undefined;
  url?: string | undefined;
  workspaceScoped?: boolean | undefined;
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

const fallbackNotify = {
  error: () => {},
  info: () => {},
};

function isRecord(value: unknown): value is InspirationRecord {
  return value !== null && typeof value === "object";
}

function asRecord(value: unknown): InspirationRecord {
  return isRecord(value) ? value : {};
}

function asInspirationIdeas(value: unknown): InspirationIdea[] {
  return Array.isArray(value) ? (value as InspirationIdea[]) : [];
}

function asInspirationChannels(value: unknown): InspirationChannel[] {
  return Array.isArray(value) ? (value as InspirationChannel[]) : [];
}

function asRecordArray(value: unknown): InspirationRecord[] {
  return Array.isArray(value) ? value.filter(isRecord).map((item) => ({ ...item })) : [];
}

function getRedirectTo(error: unknown) {
  return isRecord(error) ? error["redirectTo"] : "";
}

function getErrorMessage(error: unknown, fallback: string) {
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

function cleanId(value: unknown): RuntimeHotspotId | undefined {
  if (value === null || value === undefined) return undefined;
  const text = String(value).trim();
  return text ? (value as RuntimeHotspotId) : undefined;
}

function idMatches(left: unknown, right: unknown): boolean {
  const leftId = cleanId(left);
  const rightId = cleanId(right);
  return leftId !== undefined && rightId !== undefined && String(leftId) === String(rightId);
}

function normalizedHotspotExpansionStatus(status: unknown): string {
  return String(status || "")
    .trim()
    .toLowerCase();
}

function isTerminalHotspotExpansionStatus(status: unknown): boolean {
  return HOTSPOT_EXPANSION_TERMINAL_STATUSES.has(normalizedHotspotExpansionStatus(status));
}

function shouldPollHotspotExpansionStatus(status: unknown): boolean {
  const normalized = normalizedHotspotExpansionStatus(status);
  return HOTSPOT_EXPANSION_RUNNING_STATUSES.has(normalized) || !isTerminalHotspotExpansionStatus(normalized);
}

function createIdeasState(): IdeasState {
  return {
    loading: true,
    loadingMore: false,
    shuffling: false,
    filling: false,
    error: "",
    items: [],
    channels: [],
    industries: [],
    pagination: defaultPagination(PAGE_SIZE),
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
    hotspotSourceContentError: "",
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

export function useIdeasPageRuntime({
  initialChannelId,
  initialChannelKey = "all",
  initialPlatformId,
  initialPlatformKey = "",
  router,
  notify = fallbackNotify,
}: IdeasPageRuntimeOptions = {}) {
  const loaderRef: Ref<HTMLElement | null> = ref(null);
  const activeChannelId = ref(cleanId(initialChannelId));
  const activeChannel = ref(
    activeChannelId.value === undefined
      ? String(initialChannelKey || "all")
      : `channel:${String(activeChannelId.value)}`
  );
  const activePlatformKey = ref(String(initialPlatformKey || ""));
  const activePlatformId = ref(cleanId(initialPlatformId));
  const activePlatform = ref(
    activePlatformId.value === undefined
      ? activePlatformKey.value || "all"
      : `platform:${String(activePlatformId.value)}`
  );
  const activeHeat = ref("all");
  const activeIndustry = ref("all");
  const activeSort = ref("heatScore");
  const activeType = ref("all");
  const publishedEnd = ref("");
  const publishedStart = ref("");
  const searchKeyword = ref("");
  let observer: IntersectionObserver | null = null;
  let scrollCheckFrame = 0;
  let hasUserScrolled = false;
  let fillPollTimer = 0;
  let hotspotExpansionPollTimer = 0;
  let hotspotFiltersLoaded = false;
  let hotspotListQueryVersion = 0;
  let hotspotSourceContentVersion = 0;
  let hotspotSourceDetailVersion = 0;
  const autoFetchedHotspotSources = new Set<string>();
  const state = reactive<IdeasState>(createIdeasState());
  const hotspotAutoRefresh = useVisibleAutoRefresh({
    canRefresh: canAutoRefreshHotspots,
    delayMs: hotspotAutoRefreshDelay,
    refresh: refreshHotspotsSilently,
  });

  const filteredItems = computed(() => {
    const keyword = searchKeyword.value.trim().toLowerCase();
    return state.items.filter((item) => {
      const kind = ideaKind(item);
      const text = [ideaTitle(item), item.summary, item.source, item.sourceHost, ...(ideaTags(item) || [])]
        .join(" ")
        .toLowerCase();
      if (keyword && !text.includes(keyword)) return false;
      if (activeType.value !== "all" && kind !== activeType.value) return false;
      if (activeHeat.value !== "all" && heatLevel(item) !== activeHeat.value) return false;
      return true;
    });
  });
  const hasItems = computed(() => filteredItems.value.length > 0);
  const ideaColumns = computed(() => [filteredItems.value.map((item, index) => ({ item, index }))] as IdeaColumnItem[][]);
  const pinnedIdeas = computed(() => filteredItems.value.slice(0, 3));
  const dashboardStats = computed<IdeasDashboardStat[]>(() => [
    { label: "当前热点", value: String(state.pagination.total || state.items.length) },
    { label: "已加载", value: String(state.items.length) },
    {
      label: "可用平台",
      value: String(
        new Set(
          sourceChannelOptions.value
            .map((item) => String(item.platformId || ""))
            .filter(Boolean)
        ).size
      ),
    },
  ]);
  const sourceChannelOptions = computed<IdeasChannelOption[]>(() => {
    const rows = Array.isArray(state.channels) ? state.channels : [];
    const options = rows
      .map((item): IdeasChannelOption => {
        const row = asRecord(item);
        const channelKey = String(row["key"] || "").trim();
        return {
          channelId: row["channelId"] as string | number | undefined,
          key: channelKey,
          label: String(row["label"] || row["key"] || "").trim(),
          count: Number(row["count"] || 0),
          enabled: typeof row["enabled"] === "boolean" ? Boolean(row["enabled"]) : undefined,
          platformId: row["platformId"] as string | number | undefined,
          platformKey: String(row["platformKey"] || "").trim(),
          platformLogoUrl: resolvePlatformLogoUrl(row["platformLogoUrl"]),
          platformName: String(row["platformName"] || "").trim(),
          primaryHotlist: Boolean(row["primaryHotlist"]),
          region: String(row["region"] || "").trim(),
          scope: "channel",
          status: String(row["status"] || "").trim(),
        };
      })
      .filter((item) => item.key && item.label && item.enabled !== false);
    if (!options.some((item) => item.key === "all")) {
      options.unshift({
        key: "all",
        label: "全部平台",
        count: options.reduce((sum, item) => sum + Number(item.count || 0), 0),
        region: "all",
        scope: "all",
      });
    } else {
      const allOption = options.find((item) => item.key === "all");
      if (allOption) {
        allOption.label = "全部平台";
        allOption.region = "all";
      }
    }
    return options;
  });
  const platformOptions = computed<IdeasChannelOption[]>(() => {
    const channels = sourceChannelOptions.value.filter((item) => item.key !== "all");
    const platforms = new Map<string, IdeasChannelOption>();
    channels.forEach((item) => {
      const platformId = cleanId(item.platformId);
      if (platformId === undefined) return;
      const key = String(platformId);
      const current = platforms.get(key);
      if (current && !item.primaryHotlist) return;
      platforms.set(key, {
        count: Number(current?.count || 0) + Number(item.count || 0),
        enabled: item.enabled,
        key: `platform:${key}`,
        label: item.platformName || item.platformKey || item.label,
        platformId,
        platformKey: item.platformKey,
        platformLogoUrl: item.platformLogoUrl,
        platformName: item.platformName,
        primaryHotlist: true,
        region: item.region,
        scope: "platform",
        status: item.status,
      });
    });
    return [
      {
        count: channels.reduce((sum, item) => sum + Number(item.count || 0), 0),
        key: "all",
        label: "全部平台",
        region: "all",
        scope: "all",
      },
      ...platforms.values(),
    ];
  });
  const platformChannelOptions = computed<IdeasChannelOption[]>(() => {
    const channels = (activePlatformId.value === undefined ? [] : sourceChannelOptions.value)
      .filter(
        (item) =>
          item.key !== "all" &&
          idMatches(item.platformId, activePlatformId.value)
      )
      .map((item) => ({
        ...item,
        key: `channel:${String(item.channelId || item.key)}`,
        scope: "channel" as const,
      }));
    if (activePlatformId.value !== undefined) {
      return channels;
    }
    return [
      {
        count: 0,
        key: "all",
        label: "全部热榜",
        scope: "all",
      },
    ];
  });

  function preferredChannelForPlatform(platformId: unknown) {
    const candidates = sourceChannelOptions.value.filter(
      (item) =>
        item.key !== "all" &&
        idMatches(item.platformId, platformId)
    );
    return (
      candidates.find((item) => item.primaryHotlist && item.enabled !== false) ||
      candidates.find((item) => item.enabled !== false) ||
      candidates.find((item) => item.primaryHotlist) ||
      candidates[0]
    );
  }

  function selectPlatformChannel(platformId: unknown) {
    const selectedChannel = preferredChannelForPlatform(platformId);
    activeChannelId.value = cleanId(selectedChannel?.channelId);
    activeChannel.value = activeChannelId.value === undefined
      ? "all"
      : `channel:${String(activeChannelId.value)}`;
    return selectedChannel;
  }

  function currentHotlistRouteQuery() {
    return {
      type: "hotlist",
      ...(activeChannelId.value ? { channelId: activeChannelId.value } : {}),
      ...(activePlatformId.value ? { platformId: activePlatformId.value } : {}),
    };
  }
  const industryOptions = computed<IdeasFilterOption[]>(() => {
    const rows = Array.isArray(state.industries) ? state.industries : [];
    const options = rows
      .map((item) => {
        const row = asRecord(item);
        return {
          key: String(row["key"] || "").trim(),
          label: String(row["label"] || row["key"] || "").trim(),
          count: Number(row["count"] || 0),
        };
      })
      .filter((item) => item.key && item.label);
    if (!options.some((item) => item.key === "all")) {
      options.unshift({
        key: "all",
        label: "全部",
        count: options.reduce((sum, item) => sum + item.count, 0),
      });
    }
    return options;
  });
  const typeOptions = computed<IdeasFilterOption[]>(() => [
    { key: "all", label: "全部类型", count: state.items.length },
    ...["article", "image", "video", "audio"].map((key) => ({
      key,
      label: typeLabel(key),
      count: state.items.filter((item) => ideaKind(item) === key).length,
    })),
  ]);
  const heatOptions = computed<IdeasFilterOption[]>(() => [
    { key: "all", label: "全部热度", count: state.items.length },
    { key: "high", label: "高热", count: state.items.filter((item) => heatLevel(item) === "high").length },
    { key: "medium", label: "上升", count: state.items.filter((item) => heatLevel(item) === "medium").length },
    { key: "normal", label: "常规", count: state.items.filter((item) => heatLevel(item) === "normal").length },
  ]);
  function ideasQuery(offset = 0) {
    return {
      channelId: activeChannelId.value,
      industryKey: activeIndustry.value,
      keyword: searchKeyword.value.trim(),
      limit: PAGE_SIZE,
      offset,
      followScope: "all" as const,
      platformId: activePlatformId.value,
      platformKey: activePlatformId.value ? "" : activePlatformKey.value,
      sort: activeSort.value,
      channelKey: activeChannelId.value ? "" : activeChannel.value,
      publishedEnd: publishedEnd.value || undefined,
      publishedStart: publishedStart.value || undefined,
    };
  }

  function ideaUrl(item: InspirationIdea) {
    return ideaPath(item);
  }

  function openIdea(item: InspirationIdea) {
    const url = ideaUrl(item);
    if (!url) {
      notify.info("这个灵感暂时没有原文链接");
      return;
    }
    window.open(String(url), "_blank", "noopener,noreferrer");
  }

  function numberFromIdea(item: InspirationIdea, keys: string[]) {
    for (const key of keys) {
      const value = item[key];
      const parsed = Number(value);
      if (Number.isFinite(parsed) && parsed > 0) return parsed;
    }
    return 0;
  }

  function heatScore(item: InspirationIdea) {
    const value = Number(item.heatScore);
    return Number.isFinite(value) && value > 0 ? value : 0;
  }

  function rankNoFromIdea(item: InspirationIdea) {
    return numberFromIdea(item, ["rankNo", "latestRank", "rank", "ranking"]);
  }

  function isTimeLikeHeatText(value: unknown) {
    const text = String(value || "").trim().toLowerCase();
    if (!text) return false;
    return (
      /刚刚|分钟前|小时前|天前|今天|昨天|前天|ago|minute|hour|day/.test(text) ||
      /^\d{1,2}:\d{2}(:\d{2})?$/.test(text) ||
      /^\d{4}[-/年]\d{1,2}[-/月]\d{1,2}/.test(text)
    );
  }

  function formatSignalNumber(value: number) {
    if (value >= 10000) return `${Math.round(value / 1000) / 10}w`;
    if (value >= 1000) return `${Math.round(value / 100) / 10}k`;
    if (Number.isInteger(value)) return String(value);
    return String(Math.round(value * 10) / 10);
  }

  function heatLevel(item: InspirationIdea) {
    const score = heatScore(item);
    if (score >= 80) return "high";
    if (score >= 50) return "medium";
    return "normal";
  }

  function heatLabel(item: InspirationIdea) {
    const rawHeatText = String(item.rawHeatText || item["rawHotText"] || "").trim();
    if (rawHeatText && !isTimeLikeHeatText(rawHeatText)) return rawHeatText;
    const rawHeatValue = numberFromIdea(item, ["rawHeatValue", "rawHotValue"]);
    const heatConfidence = Number(item.heatConfidence ?? 0);
    if (rawHeatValue > 0 && heatConfidence >= 0.7 && !isTimeLikeHeatText(rawHeatText)) {
      return formatSignalNumber(rawHeatValue);
    }
    const rankNo = rankNoFromIdea(item);
    if (rankNo > 0) return `#${rankNo}`;
    const score = heatScore(item);
    if (score > 0) return formatSignalNumber(score);
    return "无";
  }

  function heatSourceLabel(item: InspirationIdea) {
    const rawHeatText = String(item.rawHeatText || item["rawHotText"] || "").trim();
    const rawHeatValue = numberFromIdea(item, ["rawHeatValue", "rawHotValue"]);
    const heatConfidence = Number(item.heatConfidence ?? 0);
    if ((rawHeatText && !isTimeLikeHeatText(rawHeatText)) || (rawHeatValue > 0 && heatConfidence >= 0.7 && !isTimeLikeHeatText(rawHeatText))) {
      return "原始热度";
    }
    if (rankNoFromIdea(item) > 0) return "来源排名";
    if (heatScore(item) > 0) return "热度分";
    return "暂无";
  }

  function typeLabel(key: string) {
    const labels: Record<string, string> = {
      article: "文章",
      audio: "音频",
      image: "图片",
      video: "视频",
    };
    return labels[key] || "灵感";
  }

  function sourceLabel(item: InspirationIdea) {
    return String(item.channelName || item.platformName || item.sourceHost || item.source || item.regionLabel || "热点来源");
  }

  function clearHotspotArticlePreview() {
    state.hotspotArticlePreviewLoading = false;
    state.hotspotArticlePreviewError = "";
    state.hotspotArticlePreview = null;
  }

  function clearHotspotSource() {
    hotspotSourceContentVersion += 1;
    hotspotSourceDetailVersion += 1;
    autoFetchedHotspotSources.clear();
    state.hotspotSourceContentError = "";
    state.hotspotSourceContentLoading = false;
    state.hotspotSourceDetail = null;
    state.hotspotSourceError = "";
    state.hotspotSourceItemId = undefined;
    state.hotspotSourceLoading = false;
  }

  function hotspotSourceQuery(channelItemId: RuntimeHotspotId | undefined) {
    const hotspotItemId = cleanId(state.hotspotDetail?.item.id);
    const sourceItemId = cleanId(channelItemId);
    if (hotspotItemId === undefined || sourceItemId === undefined) return null;
    return { channelItemId: sourceItemId, hotspotItemId };
  }

  async function loadHotspotSource(
    channelItemId: RuntimeHotspotId,
    autoFetch = true
  ) {
    const query = hotspotSourceQuery(channelItemId);
    if (!query) return null;
    const version = ++hotspotSourceDetailVersion;
    hotspotSourceContentVersion += 1;
    state.hotspotSourceItemId = query.channelItemId;
    state.hotspotSourceLoading = true;
    state.hotspotSourceError = "";
    state.hotspotSourceContentError = "";
    state.hotspotSourceContentLoading = false;
    state.hotspotSourceDetail = null;
    try {
      const detail = await getHotspotSourceDetail(query);
      if (version !== hotspotSourceDetailVersion) return detail;
      state.hotspotSourceDetail = detail;
      const sourceUrl = String(detail.canonicalUrl || detail.sourceUrl || "").trim();
      const sourceKey = `${query.hotspotItemId}:${query.channelItemId}`;
      if (
        autoFetch
        && ["article", "social"].includes(detail.inspirationType)
        && ["partial", "failed"].includes(detail.contentStatus)
        && sourceUrl
        && !autoFetchedHotspotSources.has(sourceKey)
      ) {
        autoFetchedHotspotSources.add(sourceKey);
        void ensureHotspotSourceContent(query.channelItemId);
      }
      return detail;
    } catch (error) {
      if (version === hotspotSourceDetailVersion) {
        state.hotspotSourceError = getErrorMessage(error, "热点来源加载失败");
      }
      return null;
    } finally {
      if (version === hotspotSourceDetailVersion) {
        state.hotspotSourceLoading = false;
      }
    }
  }

  async function ensureHotspotSourceContent(channelItemId: RuntimeHotspotId) {
    const query = hotspotSourceQuery(channelItemId);
    if (!query || String(state.hotspotSourceItemId) !== String(query.channelItemId)) return null;
    const version = ++hotspotSourceContentVersion;
    state.hotspotSourceContentLoading = true;
    state.hotspotSourceContentError = "";
    try {
      const submitted = await fetchHotspotSourceContent(query);
      if (version !== hotspotSourceContentVersion) return submitted;
      if (state.hotspotSourceDetail) {
        state.hotspotSourceDetail.contentStatus = submitted.contentStatus;
      }
      if (submitted.contentStatus === "ready") {
        await loadHotspotSource(query.channelItemId, false);
        return submitted;
      }
      for (let attempt = 0; attempt < 12; attempt += 1) {
        const delaySeconds = Math.max(1, Math.min(3, submitted.retryAfterSeconds || 2));
        await new Promise((resolve) => window.setTimeout(resolve, delaySeconds * 1000));
        if (
          version !== hotspotSourceContentVersion
          || String(state.hotspotSourceItemId) !== String(query.channelItemId)
        ) {
          return submitted;
        }
        const status = await getHotspotSourceContentStatus(query);
        if (version !== hotspotSourceContentVersion) return submitted;
        if (state.hotspotSourceDetail) {
          state.hotspotSourceDetail.contentStatus = status.contentStatus;
          state.hotspotSourceDetail.contentSource = status.contentSource;
          state.hotspotSourceDetail.contentQuality = status.contentQuality;
          state.hotspotSourceDetail.contentFetchedTime = status.contentFetchedTime;
        }
        if (status.contentStatus !== "fetching") {
          await loadHotspotSource(query.channelItemId, false);
          if (["blocked", "failed"].includes(status.contentStatus)) {
            state.hotspotSourceContentError = status.contentStatus === "blocked"
              ? "原文受来源访问策略限制，当前展示已有摘要和媒体。"
              : "原文补齐失败，当前展示已有摘要和媒体。";
          }
          return status;
        }
      }
      state.hotspotSourceContentError = "原文仍在后台补齐，可以稍后重新查看。";
      return submitted;
    } catch (error) {
      if (version === hotspotSourceContentVersion) {
        state.hotspotSourceContentError = getErrorMessage(error, "原文补齐失败");
      }
      return null;
    } finally {
      if (version === hotspotSourceContentVersion) {
        state.hotspotSourceContentLoading = false;
      }
    }
  }

  function hotspotArticleTarget(action: HotspotArticleReferenceAction = {}) {
    const source = action.item || (state.hotspotDetail?.item as InspirationIdea | undefined);
    return {
      ...hotspotIdentity(source),
      url: String(action.url || source?.url || "").trim(),
      workspaceScoped: Boolean(action.workspaceScoped),
    };
  }

  function hotspotIdentity(source: InspirationIdea | undefined) {
    return {
      channelKey: String(source?.channelKey || "").trim(),
      hotspotKey: String(source?.["hotspotKey"] || "").trim(),
      itemId: cleanId(source?.id),
      url: String(source?.url || "").trim(),
    };
  }

  function hasHotspotIdentity(identity: ReturnType<typeof hotspotIdentity>) {
    return Boolean(identity.itemId !== undefined || identity.hotspotKey || identity.url);
  }

  function hotspotIdentityPayload(identity: ReturnType<typeof hotspotIdentity>) {
    const payload: {
      channelKey?: string | undefined;
      hotspotKey?: string | undefined;
      itemId?: RuntimeHotspotId | undefined;
      url?: string | undefined;
    } = {};
    if (identity.channelKey) payload.channelKey = identity.channelKey;
    if (identity.itemId !== undefined) payload.itemId = identity.itemId;
    if (identity.hotspotKey) payload.hotspotKey = identity.hotspotKey;
    if (identity.url) payload.url = identity.url;
    return payload;
  }

  function articlePreviewRateLimitMessage(preview: HotspotArticlePreview) {
    const cooldownSeconds = Number(preview.cooldownSeconds || 0);
    return cooldownSeconds ? `原文预览过于频繁，请 ${cooldownSeconds} 秒后重试` : "原文预览过于频繁，请稍后重试";
  }

  function switchHeat(key: unknown) {
    activeHeat.value = String(key || "all");
  }

  function switchType(key: unknown) {
    activeType.value = String(key || "all");
  }

  function clearFillPoll() {
    if (!fillPollTimer) return;
    window.clearTimeout(fillPollTimer);
    fillPollTimer = 0;
  }

  function clearHotspotExpansionPoll() {
    if (!hotspotExpansionPollTimer) return;
    window.clearTimeout(hotspotExpansionPollTimer);
    hotspotExpansionPollTimer = 0;
  }

  function hotspotAutoRefreshDelay() {
    const nextRefreshAt = Date.parse(String(state.hotspotNextRefreshAt || ""));
    const delay = Number.isFinite(nextRefreshAt) ? nextRefreshAt - Date.now() + 1_000 : 0;
    if (delay <= 1_000) return HOTSPOT_AUTO_REFRESH_FALLBACK_MS;
    return Math.min(
      HOTSPOT_AUTO_REFRESH_MAX_DELAY_MS,
      Math.max(HOTSPOT_AUTO_REFRESH_MIN_DELAY_MS, delay)
    );
  }

  function canAutoRefreshHotspots() {
    return (
      !state.loading &&
      !state.loadingMore &&
      !state.shuffling &&
      !state.filling &&
      !state.hotspotRefreshLoading
    );
  }

  function hotspotQueryKey() {
    return JSON.stringify(ideasQuery(0));
  }

  function invalidateHotspotListQuery() {
    hotspotListQueryVersion += 1;
    return hotspotListQueryVersion;
  }

  function isCurrentHotspotListQuery(queryVersion: number) {
    return queryVersion === hotspotListQueryVersion;
  }

  function mergeRefreshedHotspots(
    currentItems: InspirationIdea[],
    refreshedItems: InspirationIdea[]
  ) {
    const refreshedKeys = new Set<string>();
    const result: InspirationIdea[] = [];
    refreshedItems.forEach((item) => {
      const key = inspirationIdeaKey(item);
      if (!key || refreshedKeys.has(key)) return;
      refreshedKeys.add(key);
      result.push(item);
    });
    currentItems.forEach((item) => {
      const key = inspirationIdeaKey(item);
      if (!key || refreshedKeys.has(key)) return;
      refreshedKeys.add(key);
      result.push(item);
    });
    return result;
  }

  function applyItems(
    payload: IdeasPayload,
    mode: "append" | "refresh" | "replace" = "replace"
  ) {
    const items = Array.isArray(payload?.items) ? asInspirationIdeas(payload.items) : [];
    const previousPagination = state.pagination;
    if (
      !hotspotFiltersLoaded &&
      Array.isArray(payload?.channels) &&
      payload.channels.length > 0
    ) {
      state.channels = asInspirationChannels(payload.channels);
    }
    state.items =
      mode === "append"
        ? mergeInspirationIdeas(state.items, items)
        : mode === "refresh"
          ? mergeRefreshedHotspots(state.items, items)
          : items;
    const nextPagination = normalizePagination(payload?.pagination, state.items.length, PAGE_SIZE);
    state.pagination =
      mode === "refresh"
        ? {
            ...nextPagination,
            hasMore: Boolean(nextPagination.hasMore || previousPagination.hasMore),
            nextOffset: state.items.length,
            total: Math.max(Number(nextPagination.total || 0), state.items.length),
          }
        : nextPagination;
    state["filling"] = Boolean(payload?.hotspotInventory?.["filling"]);
    state.hotspotCacheStatus = String(payload?.cacheStatus || "");
    state.hotspotFetchedAt = String(payload?.fetchedAt || "");
    state.hotspotPartial = Boolean(payload?.partial);
    state.hotspotStaleAt = String(payload?.staleAt || "");
    state.hotspotFailedChannels = asRecordArray(payload?.failedChannels);
    state.hotspotRefreshRecommended = Boolean(payload?.refreshRecommended);
    state.hotspotNextRefreshAt = String(payload?.nextRefreshAt || "");
    state.hotspotRateLimited = Boolean(payload?.rateLimited);
    state.hotspotCooldownSeconds = Number(payload?.cooldownSeconds || 0);
    state.hotspotRetryAfterAt = String(payload?.retryAfterAt || "");
    state.hotspotChannelHealthSummary = asRecord(payload?.channelHealthSummary);
  }

  function scheduleFillPoll(
    mode: "append" | "refresh" | "replace" = "replace",
    offset = 0,
    queryVersion = hotspotListQueryVersion
  ) {
    clearFillPoll();
    if (!state.filling || !isCurrentHotspotListQuery(queryVersion)) return;
    fillPollTimer = window.setTimeout(async () => {
      fillPollTimer = 0;
      try {
        const payload = await getHotspots(ideasQuery(offset));
        if (!isCurrentHotspotListQuery(queryVersion)) return;
        applyItems(payload, mode);
        if (state.filling) {
          scheduleFillPoll(mode, offset, queryVersion);
        } else {
          hotspotAutoRefresh.markRefreshed();
        }
      } catch {
        if (!isCurrentHotspotListQuery(queryVersion)) return;
        state.filling = false;
        hotspotAutoRefresh.schedule();
      }
    }, 1400);
  }

  async function loadInitial() {
    const queryVersion = hotspotListQueryVersion;
    state.loading = true;
    state.error = "";
    try {
      const payload = await getHotspots(ideasQuery(0));
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      applyItems(payload);
      scheduleFillPoll("replace", 0, queryVersion);
      hotspotAutoRefresh.markRefreshed();
    } catch (error) {
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      const redirect = getRedirectTo(error);
      if (redirect) {
        router?.replace?.(redirect);
        return;
      }
      const errorMessage = getErrorMessage(error, "灵感加载失败");
      state.error = errorMessage;
      notify.error(errorMessage);
    } finally {
      if (isCurrentHotspotListQuery(queryVersion)) {
        state.loading = false;
        observeLoader();
      }
    }
  }

  async function loadHotspotFilters() {
    try {
      const filters = await getHotspotFilters();
      state.channels = asInspirationChannels(filters.channels);
      state.industries = asInspirationChannels(filters.industries);
      hotspotFiltersLoaded = true;
      if (activeChannelId.value !== undefined) {
        activeChannel.value = `channel:${String(activeChannelId.value)}`;
        const selectedChannel = sourceChannelOptions.value.find((item) =>
          idMatches(item.channelId, activeChannelId.value)
        );
        if (selectedChannel?.platformId !== undefined) {
          activePlatformId.value = cleanId(selectedChannel.platformId);
          activePlatformKey.value = String(selectedChannel.platformKey || "");
          activePlatform.value = `platform:${String(activePlatformId.value)}`;
        } else {
          activeChannelId.value = undefined;
          activeChannel.value = "all";
          activePlatformId.value = undefined;
          activePlatformKey.value = "";
          activePlatform.value = "all";
          await router?.replace?.({
            path: "/ideas",
            query: currentHotlistRouteQuery(),
          });
        }
      } else if (activePlatformId.value !== undefined) {
        const selectedPlatform = platformOptions.value.find((item) =>
          idMatches(item.platformId, activePlatformId.value)
        );
        if (selectedPlatform) {
          activePlatform.value = `platform:${String(activePlatformId.value)}`;
          selectPlatformChannel(activePlatformId.value);
        } else {
          activePlatformId.value = undefined;
          activePlatformKey.value = "";
          activePlatform.value = "all";
          activeChannelId.value = undefined;
          activeChannel.value = "all";
        }
        if (router?.replace) {
          await router.replace({
            path: "/ideas",
            query: currentHotlistRouteQuery(),
          });
        }
      } else if (activePlatformKey.value) {
        const selectedPlatform = platformOptions.value.find(
          (item) => item.platformKey === activePlatformKey.value
        );
        if (selectedPlatform?.platformId !== undefined) {
          activePlatformId.value = cleanId(selectedPlatform.platformId);
          activePlatform.value = selectedPlatform.key;
          selectPlatformChannel(activePlatformId.value);
          if (router?.replace) {
            await router.replace({
              path: "/ideas",
              query: currentHotlistRouteQuery(),
            });
          }
        }
      }
    } catch {
      state.industries = [];
    }
  }

  async function loadMore() {
    if (state.loadingMore || !state.pagination.hasMore) return;
    const queryVersion = hotspotListQueryVersion;
    state.loadingMore = true;
    try {
      const offset = state.pagination.nextOffset ?? state.items.length;
      const payload = await getHotspots(ideasQuery(Number(offset)));
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      applyItems(payload, "append");
      scheduleFillPoll("append", Number(offset), queryVersion);
      hotspotAutoRefresh.markRefreshed();
    } catch (error) {
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      notify.error(getErrorMessage(error, "灵感加载失败"));
    } finally {
      if (isCurrentHotspotListQuery(queryVersion)) {
        state.loadingMore = false;
        observeLoader();
      }
    }
  }

  async function loadHotspotTrend(
    identity: ReturnType<typeof hotspotIdentity>,
    rankScope: HotspotTrendRankScope
  ) {
    state.hotspotTrendLoading = true;
    state.hotspotTrendError = "";
    state.hotspotTrend = null;
    try {
      state.hotspotTrend = normalizeHotspotTrend(
        await getHotspotTrend({
          ...hotspotIdentityPayload(identity),
          rankScope,
          timeRange: "24h",
        })
      );
    } catch {
      state.hotspotTrend = null;
      state.hotspotTrendError = "趋势加载失败";
    } finally {
      state.hotspotTrendLoading = false;
    }
  }

  async function refreshHotspotList(silent: boolean) {
    if (state.hotspotRefreshLoading) return null;
    state.hotspotRefreshLoading = true;
    const queryVersion = hotspotListQueryVersion;
    const requestQueryKey = hotspotQueryKey();
    try {
      const payload = await getHotspots(ideasQuery(0));
      if (!isCurrentHotspotListQuery(queryVersion) || requestQueryKey !== hotspotQueryKey()) return null;
      applyItems(payload, "refresh");
      scheduleFillPoll("refresh", 0, queryVersion);
      state.hotspotLastRefreshSummary = {
        cacheStatus: state.hotspotCacheStatus,
        refreshedFrom: "local_read",
        itemCount: state.items.length,
      };
      if (!silent) {
        notify.info("热点列表已更新");
        hotspotAutoRefresh.markRefreshed();
      }
      return payload;
    } catch (error) {
      if (!silent) {
        notify.error(getErrorMessage(error, "热点列表刷新失败"));
      }
      return null;
    } finally {
      state.hotspotRefreshLoading = false;
    }
  }

  async function refreshHotspots() {
    return refreshHotspotList(false);
  }

  async function refreshHotspotsSilently() {
    return refreshHotspotList(true);
  }

  async function shuffleIdeas() {
    if (state.loading || state.loadingMore || state.shuffling) return;
    clearFillPoll();
    const queryVersion = hotspotListQueryVersion;
    state.shuffling = true;
    try {
      const offset = state.pagination.hasMore ? (state.pagination.nextOffset ?? state.items.length) : 0;
      const payload = await getHotspots(ideasQuery(Number(offset)));
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      applyItems(payload);
      scheduleFillPoll("replace", Number(offset), queryVersion);
      hotspotAutoRefresh.markRefreshed();
      observeLoader();
    } catch (error) {
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      notify.error(getErrorMessage(error, "灵感换一批失败"));
    } finally {
      if (isCurrentHotspotListQuery(queryVersion)) {
        state.shuffling = false;
      }
    }
  }

  /**
   * 打开热点详情，并通过独立趋势接口加载短窗口热度。
   */
  async function openHotspotDetail(
    item: InspirationIdea,
    trendRankScope?: HotspotTrendRankScope
  ) {
    const identity = hotspotIdentity(item);
    if (!hasHotspotIdentity(identity)) {
      notify.info("这个热点暂时没有详情");
      return;
    }
    state.hotspotDetailOpen = true;
    state.hotspotDetailLoading = true;
    state.hotspotDetailError = "";
    state.hotspotDetail = null;
    clearHotspotSource();
    clearHotspotArticlePreview();
    state.hotspotTrend = null;
    state.hotspotTrendError = "";
    state.hotspotTrendLoading = false;
    try {
      state.hotspotDetail = await getHotspotDetail(hotspotIdentityPayload(identity));
      const preferredSource = state.hotspotDetail.channelOccurrences.find((source) => source.contentAvailable)
        || state.hotspotDetail.channelOccurrences.find(
          (source) => String(source.id || "") === String(state.hotspotDetail?.item.channelItemId || "")
        )
        || state.hotspotDetail.channelOccurrences[0];
      if (preferredSource?.id !== undefined) {
        void loadHotspotSource(preferredSource.id);
      }
      const detailIdentity = hotspotIdentity(state.hotspotDetail.item);
      await loadHotspotTrend(
        {
          channelKey: detailIdentity.channelKey || identity.channelKey,
          hotspotKey: detailIdentity.hotspotKey || identity.hotspotKey,
          itemId: detailIdentity.itemId ?? identity.itemId,
          url: detailIdentity.url || identity.url,
        },
        trendRankScope ?? (
          activePlatformId.value !== undefined || activeChannelId.value !== undefined
            ? "channel"
            : "global"
        )
      );
    } catch (error) {
      state.hotspotDetailError = getErrorMessage(error, "热点详情加载失败");
      notify.error(state.hotspotDetailError);
    } finally {
      state.hotspotDetailLoading = false;
    }
  }

  function closeHotspotDetail() {
    state.hotspotDetailOpen = false;
    state.hotspotDetailLoading = false;
    state.hotspotDetailError = "";
    state.hotspotDetail = null;
    clearHotspotSource();
    clearHotspotArticlePreview();
    state.hotspotTrendLoading = false;
    state.hotspotTrendError = "";
    state.hotspotTrend = null;
  }

  /**
   * 用户显式预览热点原文引用摘要，只触发按需原文抓取和 Redis 短缓存。
   */
  async function previewHotspotArticle(action: HotspotArticleReferenceAction = {}) {
    const target = hotspotArticleTarget(action);
    if (target.itemId === undefined && !target.url) {
      notify.info("这个热点暂时没有可预览的原文链接");
      return null;
    }
    state.hotspotArticlePreviewLoading = true;
    state.hotspotArticlePreviewError = "";
    try {
      const preview = normalizeHotspotArticlePreview(
        await requestHotspotArticlePreview({
          ...hotspotIdentityPayload(target),
          workspaceScoped: target.workspaceScoped,
        })
      );
      state.hotspotArticlePreview = preview;
      if (preview.rateLimited || preview.cacheStatus === "rate_limited") {
        state.hotspotArticlePreviewError = articlePreviewRateLimitMessage(preview);
      }
      return preview;
    } catch (error) {
      state.hotspotArticlePreviewError = getErrorMessage(error, "原文预览失败");
      notify.error(state.hotspotArticlePreviewError);
      return null;
    } finally {
      state.hotspotArticlePreviewLoading = false;
    }
  }

  /**
   * 打开热点拓展入口。热点拓展只展示当前 Redis session 结果，不加载历史持久化列表。
   */
  async function openHotspotExpansion(item: InspirationIdea) {
    const identity = hotspotIdentity(item);
    if (!hasHotspotIdentity(identity)) {
      notify.info("这个热点暂时不能拓展");
      return;
    }
    clearHotspotExpansionPoll();
    state.hotspotExpansionError = "";
    state.hotspotExpansionLoading = false;
    state.hotspotExpansions = [];
  }

  function upsertHotspotExpansion(expansion: HotspotExpansion) {
    const identity = hotspotExpansionIdentity(expansion);
    state.hotspotExpansions = [
      expansion,
      ...state.hotspotExpansions.filter((item) => hotspotExpansionIdentity(item) !== identity),
    ];
  }

  function hotspotExpansionIdentity(expansion: HotspotExpansion) {
    const sessionId = String(expansion.sessionId || "").trim();
    if (sessionId) return `session:${sessionId}`;
    return "";
  }

  async function refreshHotspotExpansionSession(sessionId: string) {
    const expansion = normalizeHotspotExpansion(await getHotspotExpansionSession({ sessionId }));
    upsertHotspotExpansion(expansion);
    return expansion;
  }

  function finishHotspotExpansionPoll(expansion: HotspotExpansion | null) {
    const status = normalizedHotspotExpansionStatus(expansion?.generationStatus);
    if (status === "completed") {
      if (expansion?.items?.length) {
        notify.info("热点拓展已生成");
      }
      return;
    }
    if (status === "failed" || status === "error") {
      state.hotspotExpansionError = expansion?.errorMessage || "热点拓展生成失败，可以重试";
      return;
    }
    if (status === "rate_limited") {
      state.hotspotExpansionError = hotspotExpansionRateLimitMessage(expansion);
      return;
    }
    if (status === "canceled" || status === "cancelled") {
      state.hotspotExpansionError = expansion?.errorMessage || "热点拓展任务已取消，可以重新生成";
    }
  }

  function scheduleHotspotExpansionPoll(sessionId: string, attempt = 0) {
    clearHotspotExpansionPoll();
    if (attempt >= HOTSPOT_EXPANSION_POLL_MAX_ATTEMPTS) {
      state.hotspotExpansionError = "热点拓展生成耗时较长，可稍后刷新历史结果";
      return;
    }
    hotspotExpansionPollTimer = window.setTimeout(async () => {
      hotspotExpansionPollTimer = 0;
      try {
        const expansion = await refreshHotspotExpansionSession(sessionId);
        if (isTerminalHotspotExpansionStatus(expansion?.generationStatus)) {
          finishHotspotExpansionPoll(expansion);
          return;
        }
        scheduleHotspotExpansionPoll(sessionId, attempt + 1);
      } catch (error) {
        if (attempt + 1 >= HOTSPOT_EXPANSION_POLL_MAX_ATTEMPTS) {
          state.hotspotExpansionError = getErrorMessage(error, "热点拓展结果刷新失败，可稍后手动刷新");
          return;
        }
        scheduleHotspotExpansionPoll(sessionId, attempt + 1);
      }
    }, HOTSPOT_EXPANSION_POLL_INTERVAL_MS);
  }

  /**
   * 提交热点个性化拓展生成任务。HTTP 只提交 Command + Job，不在前端假造选题结果。
   */
  async function generateHotspotExpansion(action: HotspotExpansionGenerateAction) {
    const identity = hotspotIdentity(action.item);
    if (!hasHotspotIdentity(identity)) {
      notify.info("这个热点暂时不能拓展");
      return null;
    }
    state.hotspotExpansionGenerating = true;
    state.hotspotExpansionError = "";
    try {
      const expansion = normalizeHotspotExpansion(
        await submitHotspotExpansion({
          angleCount: Math.min(Math.max(Number(action.angleCount || 6), 6), 12),
          contentForm: action.contentForm,
          force: Boolean(action.force),
          ...hotspotIdentityPayload(identity),
          targetAccountId: action.targetAccountId,
          targetPlatformKey: action.targetPlatformKey,
        })
      );
      upsertHotspotExpansion(expansion);
      if (expansion.rateLimited) {
        finishHotspotExpansionPoll(expansion);
        return expansion;
      }
      const sessionId = String(expansion.sessionId || "").trim();
      if (sessionId && shouldPollHotspotExpansionStatus(expansion.generationStatus)) {
        scheduleHotspotExpansionPoll(sessionId);
      }
      if (HOTSPOT_EXPANSION_RUNNING_STATUSES.has(normalizedHotspotExpansionStatus(expansion.generationStatus))) {
        notify.info("热点拓展任务已提交，完成后会显示在当前弹层");
      }
      return expansion;
    } catch (error) {
      state.hotspotExpansionError = getErrorMessage(error, "热点拓展生成失败");
      notify.error(state.hotspotExpansionError);
      return null;
    } finally {
      state.hotspotExpansionGenerating = false;
    }
  }

  /**
   * 选择一个拓展选题包并保存在热点模块内；当前阶段不跳转写作页、不创建正文。
   */
  async function selectHotspotExpansionItem(action: HotspotExpansionSelectAction) {
    state.hotspotExpansionSelecting = true;
    state.hotspotExpansionError = "";
    try {
      const sessionId = String(action.sessionId || "").trim();
      if (!sessionId || cleanId(action.sessionItemId) === undefined) {
        throw new Error("请选择已生成的热点拓展选题");
      }
      const payload = normalizeHotspotExpansionCreatePayload(
        await chooseHotspotExpansion({
          sessionId,
          sessionItemId: action.sessionItemId,
        })
      );
      state.hotspotExpansions = state.hotspotExpansions.map((expansion) => ({
        ...expansion,
        items: expansion.items.map((item) => ({
          ...item,
          selected: sessionId
            ? String(expansion.sessionId || "").trim() === sessionId && idMatches(item.sessionItemId || item.id, action.sessionItemId)
              ? true
              : item.selected
            : item.selected,
        })),
      }));
      notify.info("选题已保存到热点灵感");
      return payload;
    } catch (error) {
      state.hotspotExpansionError = getErrorMessage(error, "保存选题失败");
      notify.error(state.hotspotExpansionError);
      return null;
    } finally {
      state.hotspotExpansionSelecting = false;
    }
  }

  function checkScrollLoader() {
    scrollCheckFrame = 0;
    if (state.loading || state.loadingMore || !state.pagination.hasMore) return;
    const sentinel = loaderRef.value;
    if (sentinel) {
      const rect = sentinel.getBoundingClientRect();
      if (rect.top <= window.innerHeight + 560) {
        loadMore();
      }
      return;
    }
    const doc = document.documentElement;
    const remaining = doc.scrollHeight - doc.scrollTop - window.innerHeight;
    if (remaining <= 700) {
      loadMore();
    }
  }

  function scheduleScrollLoader() {
    if (scrollCheckFrame) return;
    scrollCheckFrame = window.requestAnimationFrame(checkScrollLoader);
  }

  function markIdeasScrollIntent() {
    hasUserScrolled = true;
    scheduleScrollLoader();
  }

  function handleIdeasScroll() {
    if (!hasUserScrolled) return;
    scheduleScrollLoader();
  }

  function handleIdeasKeydown(event: KeyboardEvent) {
    const keys = new Set(["ArrowDown", "PageDown", "End", " "]);
    if (!keys.has(event.key)) return;
    markIdeasScrollIntent();
  }

  async function switchChannel(key: unknown) {
    let nextKey = String(key || "all");
    if (nextKey === "all" && activePlatformId.value !== undefined) {
      const preferred = preferredChannelForPlatform(activePlatformId.value);
      nextKey = preferred?.channelId === undefined
        ? "all"
        : `channel:${String(preferred.channelId)}`;
    }
    if (nextKey === activeChannel.value) return;
    const selected = platformChannelOptions.value.find((item) => item.key === nextKey);
    activeChannelId.value =
      selected?.scope === "channel" ? cleanId(selected.channelId) : undefined;
    if (selected?.scope === "channel" && selected.platformId !== undefined) {
      activePlatformId.value = cleanId(selected.platformId);
      activePlatformKey.value = String(selected.platformKey || "");
      activePlatform.value = `platform:${String(activePlatformId.value)}`;
    }
    activeChannel.value = nextKey;
    if (router?.replace) {
      await router.replace({
        path: "/ideas",
        query: currentHotlistRouteQuery(),
      });
      await reloadFromFirstPage();
      return;
    }
    await reloadFromFirstPage();
  }

  async function switchPlatform(key: unknown) {
    const nextKey = String(key || "all");
    if (nextKey === activePlatform.value) return;
    const selected = platformOptions.value.find((item) => item.key === nextKey);
    activePlatformId.value =
      selected?.scope === "platform" ? cleanId(selected.platformId) : undefined;
    activePlatformKey.value =
      selected?.scope === "platform" ? String(selected.platformKey || "") : "";
    activePlatform.value = nextKey;
    if (activePlatformId.value !== undefined) {
      selectPlatformChannel(activePlatformId.value);
    } else {
      activeChannelId.value = undefined;
      activeChannel.value = "all";
    }
    if (router?.replace) {
      await router.replace({
        path: "/ideas",
        query: currentHotlistRouteQuery(),
      });
      await reloadFromFirstPage();
      return;
    }
    await reloadFromFirstPage();
  }

  async function switchIndustry(key: unknown) {
    const nextKey = String(key || "all");
    if (nextKey === activeIndustry.value) return;
    activeIndustry.value = nextKey;
    await reloadFromFirstPage();
  }

  async function switchSort(key: unknown) {
    const nextKey = String(key || "heat-score");
    const mappedSort = hotspotSortQueryValue(nextKey);
    if (mappedSort === activeSort.value && !state.loading) return;
    activeSort.value = mappedSort;
    activeHeat.value = "all";
    await reloadFromFirstPage();
  }

  async function submitSearch(filters: { end?: unknown; keyword?: unknown; start?: unknown }) {
    const nextStart = String(filters?.start || "").trim();
    const nextEnd = String(filters?.end || "").trim();
    if (nextStart && nextEnd && nextStart >= nextEnd) {
      notify.error("发布时间的开始时间必须早于结束时间");
      return;
    }
    publishedStart.value = nextStart;
    publishedEnd.value = nextEnd;
    searchKeyword.value = String(filters?.keyword || "").trim();
    await reloadFromFirstPage();
  }

  async function reloadFromFirstPage() {
    invalidateHotspotListQuery();
    hasUserScrolled = false;
    hotspotAutoRefresh.clear();
    clearFillPoll();
    state.items = [];
    state.loadingMore = false;
    state.shuffling = false;
    state.filling = false;
    state.pagination = normalizePagination(null, 0, PAGE_SIZE);
    await loadInitial();
  }

  /**
   * 同步外部路由筛选，不通过重建组件来刷新热点运行时。
   */
  async function syncRouteFilters(filters: IdeasRouteFilters): Promise<boolean> {
    let nextChannelId = cleanId(filters.channelId);
    let nextPlatformId = cleanId(filters.platformId);
    let nextPlatformKey = String(filters.platformKey || "");
    let invalidRouteFilter = false;
    if (hotspotFiltersLoaded && nextPlatformId === undefined && nextPlatformKey) {
      const selectedPlatform = platformOptions.value.find(
        (item) => item.platformKey === nextPlatformKey
      );
      nextPlatformId = cleanId(selectedPlatform?.platformId);
      if (nextPlatformId === undefined) {
        nextPlatformKey = "";
        invalidRouteFilter = true;
      }
    }
    if (hotspotFiltersLoaded && nextChannelId !== undefined) {
      const selectedChannel = sourceChannelOptions.value.find((item) =>
        idMatches(item.channelId, nextChannelId)
      );
      if (selectedChannel?.platformId !== undefined) {
        nextPlatformId = cleanId(selectedChannel.platformId);
        nextPlatformKey = String(selectedChannel.platformKey || "");
      } else {
        nextChannelId = undefined;
        nextPlatformId = undefined;
        nextPlatformKey = "";
        invalidRouteFilter = true;
      }
    } else if (hotspotFiltersLoaded && nextPlatformId !== undefined) {
      const selectedPlatform = platformOptions.value.find((item) =>
        idMatches(item.platformId, nextPlatformId)
      );
      if (selectedPlatform) {
        nextPlatformKey = String(selectedPlatform.platformKey || "");
        nextChannelId = cleanId(preferredChannelForPlatform(nextPlatformId)?.channelId);
      } else {
        nextPlatformId = undefined;
        nextPlatformKey = "";
        invalidRouteFilter = true;
      }
    }
    const nextChannel = nextChannelId === undefined
      ? String(filters.channelKey || "all")
      : `channel:${String(nextChannelId)}`;
    const nextPlatform = nextPlatformId === undefined
      ? nextPlatformKey || "all"
      : `platform:${String(nextPlatformId)}`;
    const changed =
      String(activeChannelId.value ?? "") !== String(nextChannelId ?? "") ||
      String(activePlatformId.value ?? "") !== String(nextPlatformId ?? "") ||
      activeChannel.value !== nextChannel ||
      activePlatform.value !== nextPlatform;
    if (!changed && !invalidRouteFilter) return false;

    activeChannelId.value = nextChannelId;
    activeChannel.value = nextChannel;
    activePlatformId.value = nextPlatformId;
    activePlatformKey.value = nextPlatformKey;
    activePlatform.value = nextPlatform;

    if (hotspotFiltersLoaded && nextChannelId !== undefined) {
      const selectedChannel = sourceChannelOptions.value.find((item) =>
        idMatches(item.channelId, nextChannelId)
      );
      if (selectedChannel?.platformId !== undefined) {
        activePlatformId.value = cleanId(selectedChannel.platformId);
        activePlatformKey.value = String(selectedChannel.platformKey || "");
        activePlatform.value = `platform:${String(activePlatformId.value)}`;
      }
    } else if (hotspotFiltersLoaded && nextPlatformId !== undefined) {
      selectPlatformChannel(nextPlatformId);
    }

    if (router?.replace && (
      invalidRouteFilter ||
      (
        activePlatformId.value !== undefined &&
        activeChannelId.value !== undefined &&
        cleanId(filters.channelId) === undefined
      )
    )) {
      await router.replace({
        path: "/ideas",
        query: currentHotlistRouteQuery(),
      });
    }

    await reloadFromFirstPage();
    return true;
  }

  async function observeLoader() {
    await nextTick();
    if (!observer) return;
    observer.disconnect();
    if (state.pagination.hasMore && loaderRef.value) {
      observer.observe(loaderRef.value);
    }
  }

  onMounted(async () => {
    hasUserScrolled = false;
    if (typeof IntersectionObserver !== "undefined") {
      observer = new IntersectionObserver(
        (entries) => {
          if (hasUserScrolled && entries.some((entry) => entry.isIntersecting)) {
            loadMore();
          }
        },
        { rootMargin: "360px" }
      );
    }
    window.addEventListener("wheel", markIdeasScrollIntent, { passive: true });
    window.addEventListener("touchmove", markIdeasScrollIntent, { passive: true });
    window.addEventListener("keydown", handleIdeasKeydown);
    window.addEventListener("scroll", handleIdeasScroll, { passive: true });
    document.addEventListener("scroll", handleIdeasScroll, { passive: true, capture: true });
    await loadHotspotFilters();
    await loadInitial();
  });

  onBeforeUnmount(() => {
    invalidateHotspotListQuery();
    observer?.disconnect();
    clearFillPoll();
    clearHotspotExpansionPoll();
    window.removeEventListener("wheel", markIdeasScrollIntent);
    window.removeEventListener("touchmove", markIdeasScrollIntent);
    window.removeEventListener("keydown", handleIdeasKeydown);
    window.removeEventListener("scroll", handleIdeasScroll);
    document.removeEventListener("scroll", handleIdeasScroll, { capture: true });
    if (scrollCheckFrame) {
      window.cancelAnimationFrame(scrollCheckFrame);
      scrollCheckFrame = 0;
    }
  });

  return {
    activeChannel,
    activeHeat,
    activeIndustry,
    activeSort,
    activeType,
    activePlatform,
    dashboardStats,
    filteredItems,
    hasItems,
    heatLabel,
    heatSourceLabel,
    heatOptions,
    ideaClass: ideaCardClass,
    ideaColumns,
    ideaImage,
    ideaKind,
    ideaMark,
    ideaTags,
    ideaTime,
    ideaTitle,
    ideaUrl,
    industryOptions,
    loaderRef,
    closeHotspotDetail,
    openIdea,
    openHotspotExpansion,
    openHotspotDetail,
    loadHotspotSource,
    pinnedIdeas,
    platformChannelOptions,
    platformOptions,
    previewHotspotArticle,
    ensureHotspotSourceContent,
    publishedEnd,
    publishedStart,
    refreshHotspots,
    searchKeyword,
    generateHotspotExpansion,
    selectHotspotExpansionItem,
    shuffleIdeas,
    sourceLabel,
    state,
    syncRouteFilters,
    switchChannel,
    switchHeat,
    switchIndustry,
    switchPlatform,
    switchSort,
    switchType,
    submitSearch,
    typeOptions,
  };
}
