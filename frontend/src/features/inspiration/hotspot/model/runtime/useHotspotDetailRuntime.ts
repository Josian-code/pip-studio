import type { Ref } from "vue";

import type { InspirationIdea } from "@/entities/inspiration";
import {
  fetchHotspotSourceContent,
  getHotspotDetail,
  getHotspotSourceContentStatus,
  getHotspotSourceDetail,
  getHotspotTrend,
  normalizeHotspotArticlePreview,
  normalizeHotspotTrend,
  previewHotspotArticle as requestHotspotArticlePreview,
} from "../../api";
import type { HotspotArticlePreview } from "../../api";
import type { IdeasState } from "../types";

type HotspotId = string | number;
export type HotspotTrendRankScope = "global" | "channel";

interface HotspotIdentity {
  channelKey: string;
  hotspotKey: string;
  itemId: HotspotId | undefined;
  url: string;
}

interface NotifyLike {
  error: (message: string) => void;
  info: (message: string) => void;
}

interface HotspotDetailRuntimeOptions {
  activeChannelId: Ref<HotspotId | undefined>;
  activePlatformId: Ref<HotspotId | undefined>;
  cleanId: (value: unknown) => HotspotId | undefined;
  errorMessage: (error: unknown, fallback: string) => string;
  hasIdentity: (identity: HotspotIdentity) => boolean;
  identify: (item: InspirationIdea | undefined) => HotspotIdentity;
  identityPayload: (identity: HotspotIdentity) => {
    channelKey?: string | undefined;
    hotspotKey?: string | undefined;
    itemId?: HotspotId | undefined;
    url?: string | undefined;
  };
  notify: NotifyLike;
  state: IdeasState;
}

export interface HotspotArticleReferenceAction {
  item?: InspirationIdea | undefined;
  selectedExpansionId?: HotspotId | undefined;
  selectedExpansionItemId?: HotspotId | undefined;
  url?: string | undefined;
  workspaceScoped?: boolean | undefined;
}

export function useHotspotDetailRuntime({
  activeChannelId,
  activePlatformId,
  cleanId,
  errorMessage,
  hasIdentity,
  identify,
  identityPayload,
  notify,
  state,
}: HotspotDetailRuntimeOptions) {
  let sourceContentVersion = 0;
  let sourceDetailVersion = 0;
  const autoFetchedSources = new Set<string>();

  function clearArticlePreview() {
    state.hotspotArticlePreviewLoading = false;
    state.hotspotArticlePreviewError = "";
    state.hotspotArticlePreview = null;
  }

  function clearSource() {
    sourceContentVersion += 1;
    sourceDetailVersion += 1;
    autoFetchedSources.clear();
    state.hotspotSourceContentLoading = false;
    state.hotspotSourceDetail = null;
    state.hotspotSourceError = "";
    state.hotspotSourceItemId = undefined;
    state.hotspotSourceLoading = false;
  }

  function sourceQuery(channelItemId: HotspotId | undefined) {
    const hotspotItemId = cleanId(state.hotspotDetail?.item.id);
    const sourceItemId = cleanId(channelItemId);
    if (hotspotItemId === undefined || sourceItemId === undefined) return null;
    return { channelItemId: sourceItemId, hotspotItemId };
  }

  async function loadHotspotSource(channelItemId: HotspotId, autoFetch = true) {
    const query = sourceQuery(channelItemId);
    if (!query) return null;
    const version = ++sourceDetailVersion;
    sourceContentVersion += 1;
    state.hotspotSourceItemId = query.channelItemId;
    state.hotspotSourceLoading = true;
    state.hotspotSourceError = "";
    state.hotspotSourceContentLoading = false;
    state.hotspotSourceDetail = null;
    try {
      const detail = await getHotspotSourceDetail(query);
      if (version !== sourceDetailVersion) return detail;
      state.hotspotSourceDetail = detail;
      const sourceUrl = String(detail.canonicalUrl || detail.sourceUrl || "").trim();
      const sourceKey = `${query.hotspotItemId}:${query.channelItemId}`;
      if (
        autoFetch
        && ["article", "social"].includes(detail.inspirationType)
        && detail.contentStatus === "unavailable"
        && sourceUrl
        && !autoFetchedSources.has(sourceKey)
      ) {
        autoFetchedSources.add(sourceKey);
        void ensureHotspotSourceContent(query.channelItemId);
      }
      return detail;
    } catch {
      if (version === sourceDetailVersion) state.hotspotSourceError = "该来源暂时无法查看";
      return null;
    } finally {
      if (version === sourceDetailVersion) state.hotspotSourceLoading = false;
    }
  }

  async function ensureHotspotSourceContent(channelItemId: HotspotId) {
    const query = sourceQuery(channelItemId);
    if (!query || String(state.hotspotSourceItemId) !== String(query.channelItemId)) return null;
    const version = ++sourceContentVersion;
    state.hotspotSourceContentLoading = true;
    try {
      const submitted = await fetchHotspotSourceContent(query);
      if (version !== sourceContentVersion) return submitted;
      if (state.hotspotSourceDetail) state.hotspotSourceDetail.contentStatus = submitted.contentStatus;
      if (submitted.contentStatus === "ready") {
        await loadHotspotSource(query.channelItemId, false);
        return submitted;
      }
      for (let attempt = 0; attempt < 12; attempt += 1) {
        const delaySeconds = Math.max(1, Math.min(3, submitted.retryAfterSeconds || 2));
        await new Promise((resolve) => window.setTimeout(resolve, delaySeconds * 1000));
        if (
          version !== sourceContentVersion
          || String(state.hotspotSourceItemId) !== String(query.channelItemId)
        ) {
          return submitted;
        }
        const status = await getHotspotSourceContentStatus(query);
        if (version !== sourceContentVersion) return submitted;
        if (state.hotspotSourceDetail) {
          state.hotspotSourceDetail.contentStatus = status.contentStatus;
          state.hotspotSourceDetail.contentSource = status.contentSource;
          state.hotspotSourceDetail.contentQuality = status.contentQuality;
          state.hotspotSourceDetail.contentFetchedTime = status.contentFetchedTime;
        }
        if (status.contentStatus !== "fetching") {
          await loadHotspotSource(query.channelItemId, false);
          return status;
        }
      }
      if (state.hotspotSourceDetail) state.hotspotSourceDetail.contentStatus = "unavailable";
      return submitted;
    } catch {
      if (version === sourceContentVersion && state.hotspotSourceDetail) {
        state.hotspotSourceDetail.contentStatus = "unavailable";
      }
      return null;
    } finally {
      if (version === sourceContentVersion) state.hotspotSourceContentLoading = false;
    }
  }

  function articleTarget(action: HotspotArticleReferenceAction = {}) {
    const source = action.item || (state.hotspotDetail?.item as InspirationIdea | undefined);
    return {
      ...identify(source),
      url: String(action.url || source?.url || "").trim(),
      workspaceScoped: Boolean(action.workspaceScoped),
    };
  }

  function articleRateLimitMessage(preview: HotspotArticlePreview) {
    const cooldownSeconds = Number(preview.cooldownSeconds || 0);
    return cooldownSeconds
      ? `原文预览过于频繁，请 ${cooldownSeconds} 秒后重试`
      : "原文预览过于频繁，请稍后重试";
  }

  async function loadTrend(identity: HotspotIdentity, rankScope: HotspotTrendRankScope) {
    state.hotspotTrendLoading = true;
    state.hotspotTrendError = "";
    state.hotspotTrend = null;
    try {
      state.hotspotTrend = normalizeHotspotTrend(
        await getHotspotTrend({
          ...identityPayload(identity),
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

  async function openHotspotDetail(item: InspirationIdea, trendRankScope?: HotspotTrendRankScope) {
    const identity = identify(item);
    if (!hasIdentity(identity)) {
      notify.info("这个热点暂时没有详情");
      return;
    }
    state.hotspotDetailOpen = true;
    state.hotspotDetailLoading = true;
    state.hotspotDetailError = "";
    state.hotspotDetail = null;
    clearSource();
    clearArticlePreview();
    state.hotspotTrend = null;
    state.hotspotTrendError = "";
    state.hotspotTrendLoading = false;
    try {
      state.hotspotDetail = await getHotspotDetail(identityPayload(identity));
      const activeSourceChannelId = cleanId(activeChannelId.value);
      const preferredSource = state.hotspotDetail.channelOccurrences.find(
          (source) => String(source.id || "") === String(item.channelItemId || "")
        )
        || state.hotspotDetail.channelOccurrences.find(
          (source) => activeSourceChannelId !== undefined
            && String(source.channelId || "") === String(activeSourceChannelId)
        )
        || state.hotspotDetail.channelOccurrences.find(
          (source) => String(source.channelKey || "") === String(item.channelKey || "")
        )
        || state.hotspotDetail.channelOccurrences.find(
          (source) => String(source.id || "") === String(state.hotspotDetail?.item.channelItemId || "")
        )
        || state.hotspotDetail.channelOccurrences.find((source) => source.contentAvailable)
        || state.hotspotDetail.channelOccurrences[0];
      if (preferredSource?.id !== undefined) void loadHotspotSource(preferredSource.id);
      const detailIdentity = identify(state.hotspotDetail.item);
      await loadTrend(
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
      state.hotspotDetailError = errorMessage(error, "热点详情加载失败");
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
    clearSource();
    clearArticlePreview();
    state.hotspotTrendLoading = false;
    state.hotspotTrendError = "";
    state.hotspotTrend = null;
  }

  async function previewHotspotArticle(action: HotspotArticleReferenceAction = {}) {
    const target = articleTarget(action);
    if (target.itemId === undefined && !target.url) {
      notify.info("这个热点暂时没有可预览的原文链接");
      return null;
    }
    state.hotspotArticlePreviewLoading = true;
    state.hotspotArticlePreviewError = "";
    try {
      const preview = normalizeHotspotArticlePreview(
        await requestHotspotArticlePreview({
          ...identityPayload(target),
          workspaceScoped: target.workspaceScoped,
        })
      );
      state.hotspotArticlePreview = preview;
      if (preview.rateLimited || preview.cacheStatus === "rate_limited") {
        state.hotspotArticlePreviewError = articleRateLimitMessage(preview);
      }
      return preview;
    } catch (error) {
      state.hotspotArticlePreviewError = errorMessage(error, "原文预览失败");
      notify.error(state.hotspotArticlePreviewError);
      return null;
    } finally {
      state.hotspotArticlePreviewLoading = false;
    }
  }

  return {
    closeHotspotDetail,
    dispose: clearSource,
    ensureHotspotSourceContent,
    loadHotspotSource,
    openHotspotDetail,
    previewHotspotArticle,
  };
}
