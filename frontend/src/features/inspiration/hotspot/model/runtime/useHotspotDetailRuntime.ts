import type { Ref } from "vue";

import type { InspirationIdea } from "@/entities/inspiration";
import {
  getHotspotDetail,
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
  let sourceDetailVersion = 0;

  function clearArticlePreview() {
    state.hotspotArticlePreviewLoading = false;
    state.hotspotArticlePreviewError = "";
    state.hotspotArticlePreview = null;
  }

  function clearSource() {
    sourceDetailVersion += 1;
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

  async function loadHotspotSource(channelItemId: HotspotId) {
    const query = sourceQuery(channelItemId);
    if (!query) return null;
    const version = ++sourceDetailVersion;
    state.hotspotSourceItemId = query.channelItemId;
    state.hotspotSourceLoading = true;
    state.hotspotSourceError = "";
    state.hotspotSourceDetail = null;
    try {
      const detail = await getHotspotSourceDetail(query);
      if (version !== sourceDetailVersion) return detail;
      state.hotspotSourceDetail = detail;
      return detail;
    } catch {
      if (version === sourceDetailVersion) state.hotspotSourceError = "该来源暂时无法查看";
      return null;
    } finally {
      if (version === sourceDetailVersion) state.hotspotSourceLoading = false;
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
      const firstSource = state.hotspotDetail.channelOccurrences[0];
      if (firstSource?.id !== undefined) void loadHotspotSource(firstSource.id);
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
    loadHotspotSource,
    openHotspotDetail,
    previewHotspotArticle,
  };
}
