import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, type Ref } from "vue";

import {
  ideaCardClass,
  ideaImage,
  ideaKind,
  ideaMark,
  ideaPath,
  ideaTags,
  ideaTime,
  ideaTitle,
  inspirationIdeaKey,
  normalizePagination,
} from "@/entities/inspiration";
import type { InspirationChannel, InspirationIdea } from "@/entities/inspiration";
import { resolvePlatformLogoUrl } from "@/entities/platform/config/platformLogoAssets";
import { getHotspotFilters, getHotspots } from "../../api";
import { HotspotPageWindow } from "../hotspot-page-window";
import { useVisibleAutoRefresh } from "../../../model/useVisibleAutoRefresh";
import type { IdeasPayload, IdeasState } from "../types";
import {
  heatLabel,
  heatLevel,
  heatScore,
  heatSourceLabel,
  sourceLabel,
  typeLabel,
} from "../hotspot-list-display";
import type {
  IdeasChannelOption,
  IdeasDashboardStat,
  IdeasFilterOption,
  IdeasPageRuntimeOptions,
  IdeasRouteFilters,
  NotifyLike,
  RouterLike,
  RuntimeHotspotId,
} from "./hotspot-runtime-support";
import {
  asInspirationChannels,
  asInspirationIdeas,
  asRecord,
  asRecordArray,
  cleanId,
  getErrorMessage,
  getRedirectTo,
  idMatches,
} from "./hotspot-runtime-support";

const HOTSPOT_AUTO_REFRESH_FALLBACK_MS = 30_000;
const HOTSPOT_AUTO_REFRESH_MIN_DELAY_MS = 5_000;
const HOTSPOT_AUTO_REFRESH_MAX_DELAY_MS = 5 * 60_000;
const HOTSPOT_SORT_QUERY_VALUE = "heatScore";
const HOTSPOT_SORT_FILTER_KEY = "heat-score";
const PAGE_SIZE = 30;

type IdeaColumnItem = {
  item: InspirationIdea;
  index: number;
};

export { cleanId, getErrorMessage, idMatches } from "./hotspot-runtime-support";
export {
  heatLabel,
  heatLevel,
  heatScore,
  heatSourceLabel,
  sourceLabel,
  typeLabel,
} from "../hotspot-list-display";
export type {
  IdeasChannelOption,
  IdeasDashboardStat,
  IdeasFilterOption,
  IdeasPageRuntimeOptions,
  IdeasRouteFilters,
  NotifyLike,
  RouterLike,
  RuntimeHotspotId,
} from "./hotspot-runtime-support";

/** 将前端可见排序筛选项转换为后端热点查询排序值。 */
export function hotspotSortQueryValue(value: unknown): string {
  void value;
  return HOTSPOT_SORT_QUERY_VALUE;
}

/** 将后端热点排序值转换为前端可见筛选项。 */
export function hotspotSortFilterKey(value: unknown): string {
  void value;
  return HOTSPOT_SORT_FILTER_KEY;
}

interface HotspotListRuntimeOptions extends IdeasPageRuntimeOptions {
  state: IdeasState;
}

export function useHotspotListRuntime({
  initialChannelId,
  initialChannelKey = "all",
  initialPlatformId,
  initialPlatformKey = "",
  router,
  notify = { error: () => {}, info: () => {} },
  state,
}: HotspotListRuntimeOptions) {
  const pageWindow = new HotspotPageWindow();
  const loaderRef: Ref<HTMLElement | null> = ref(null);
  const activeChannelId = ref<RuntimeHotspotId | undefined>(cleanId(initialChannelId));
  const activeChannel = ref(
    activeChannelId.value === undefined
      ? String(initialChannelKey || "all")
      : `channel:${String(activeChannelId.value)}`
  );
  const activePlatformKey = ref(String(initialPlatformKey || ""));
  const activePlatformId = ref<RuntimeHotspotId | undefined>(cleanId(initialPlatformId));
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
  let previousScrollTop = 0;
  let scrollingBackward = false;
  let fillPollTimer = 0;
  let fillPollVersion = 0;
  let hotspotFiltersLoaded = false;
  let hotspotListQueryVersion = 0;

  const hotspotAutoRefresh = useVisibleAutoRefresh({
    canRefresh: canAutoRefreshHotspots,
    delayMs: hotspotAutoRefreshDelay,
    refresh: refreshHotspotsSilently,
  });

  const filteredItems = computed(() => {
    const keyword = searchKeyword.value.trim().toLowerCase();
    return state.items.filter((item) => {
      const kind = ideaKind(item);
      const text = keyword ? [ideaTitle(item), item.summary, item.source, item.sourceHost, ...(ideaTags(item) || [])]
        .join(" ")
        .toLowerCase() : "";
      if (keyword && !text.includes(keyword)) return false;
      if (activeType.value !== "all" && kind !== activeType.value) return false;
      if (activeHeat.value !== "all" && heatLevel(item) !== activeHeat.value) return false;
      return true;
    });
  });
  const hasItems = computed(() => filteredItems.value.length > 0);
  const ideaColumns = computed(() => [filteredItems.value.map((item, index) => ({ item, index }))] as IdeaColumnItem[][]);
  const pinnedIdeas = computed(() => filteredItems.value.slice(0, 3));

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
        (item) => item.key !== "all" && idMatches(item.platformId, activePlatformId.value)
      )
      .map((item) => {
        const prefix = `${item.platformName} · `;
        return {
          ...item,
          label: item.label.startsWith(prefix) ? item.label.slice(prefix.length) : item.label,
          key: `channel:${String(item.channelId || item.key)}`,
          scope: "channel" as const,
        };
      });
    if (activePlatformId.value !== undefined) return channels;
    return [{ count: 0, key: "all", label: "全部热榜", scope: "all" }];
  });

  function preferredChannelForPlatform(platformId: unknown) {
    const candidates = sourceChannelOptions.value.filter(
      (item) => item.key !== "all" && idMatches(item.platformId, platformId)
    );
    return (
      candidates.find((item) => item.primaryHotlist && item.enabled !== false)
      || candidates.find((item) => item.enabled !== false)
      || candidates.find((item) => item.primaryHotlist)
      || candidates[0]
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

  function switchHeat(key: unknown) {
    activeHeat.value = String(key || "all");
  }

  function switchType(key: unknown) {
    activeType.value = String(key || "all");
  }

  function clearFillPoll() {
    fillPollVersion += 1;
    if (!fillPollTimer) return;
    window.clearTimeout(fillPollTimer);
    fillPollTimer = 0;
  }

  function hotspotAutoRefreshDelay() {
    const nextRefreshAt = Date.parse(String(state.hotspotNextRefreshAt || ""));
    const delay = Number.isFinite(nextRefreshAt) ? nextRefreshAt - Date.now() + 1_000 : 0;
    if (delay <= 1_000) return HOTSPOT_AUTO_REFRESH_FALLBACK_MS;
    return Math.min(HOTSPOT_AUTO_REFRESH_MAX_DELAY_MS, Math.max(HOTSPOT_AUTO_REFRESH_MIN_DELAY_MS, delay));
  }

  function canAutoRefreshHotspots() {
    return !state.loading && !state.loadingMore && !state.shuffling && !state.filling && !state.hotspotRefreshLoading;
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

  function applyItems(payload: IdeasPayload, mode: "append" | "prepend" | "refresh" | "replace" = "replace", offset = 0) {
    const items = Array.isArray(payload?.items) ? asInspirationIdeas(payload.items) : [];
    if (!hotspotFiltersLoaded && Array.isArray(payload?.channels) && payload.channels.length > 0) {
      state.channels = asInspirationChannels(payload.channels);
    }
    const window = pageWindow.apply(items, payload.pagination, mode, offset);
    state.items = window.items;
    state.pagination = window.pagination;
    state.filling = Boolean(payload?.hotspotInventory?.["filling"]);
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

  function scheduleFillPoll(mode: "append" | "refresh" | "replace" = "replace", offset = 0, queryVersion = hotspotListQueryVersion) {
    clearFillPoll();
    if (!state.filling || !isCurrentHotspotListQuery(queryVersion)) return;
    const pollVersion = fillPollVersion;
    fillPollTimer = window.setTimeout(async () => {
      fillPollTimer = 0;
      try {
        const payload = await getHotspots(ideasQuery(offset));
        if (!isCurrentHotspotListQuery(queryVersion) || pollVersion !== fillPollVersion) return;
        applyItems(payload, mode === "replace" ? "refresh" : mode, offset);
        if (state.filling) scheduleFillPoll(mode, offset, queryVersion);
        else hotspotAutoRefresh.markRefreshed();
      } catch {
        if (!isCurrentHotspotListQuery(queryVersion) || pollVersion !== fillPollVersion) return;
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
        const selectedChannel = sourceChannelOptions.value.find((item) => idMatches(item.channelId, activeChannelId.value));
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
          await router?.replace?.({ path: "/ideas", query: currentHotlistRouteQuery() });
        }
      } else if (activePlatformId.value !== undefined) {
        const selectedPlatform = platformOptions.value.find((item) => idMatches(item.platformId, activePlatformId.value));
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
        if (router?.replace) await router.replace({ path: "/ideas", query: currentHotlistRouteQuery() });
      } else if (activePlatformKey.value) {
        const selectedPlatform = platformOptions.value.find((item) => item.platformKey === activePlatformKey.value);
        if (selectedPlatform?.platformId !== undefined) {
          activePlatformId.value = cleanId(selectedPlatform.platformId);
          activePlatform.value = selectedPlatform.key;
          selectPlatformChannel(activePlatformId.value);
          if (router?.replace) await router.replace({ path: "/ideas", query: currentHotlistRouteQuery() });
        }
      }
    } catch {
      state.industries = [];
    }
  }

  async function loadMore() {
    if (state.hotspotRefreshLoading || state.loadingMore || !state.pagination.hasMore) return;
    const queryVersion = hotspotListQueryVersion;
    state.loadingMore = true;
    clearFillPoll();
    try {
      const offset = state.pagination.nextOffset ?? state.items.length;
      const payload = await getHotspots(ideasQuery(Number(offset)));
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      applyItems(payload, "append", Number(offset));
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

  /** 上滑进入缓存窗口顶部时回读前一页，不让长列表对象永久留在内存。 */
  async function onHotspotWindowChange(keys: Array<string | number>) {
    if (!hasUserScrolled || !scrollingBackward || state.loading || state.loadingMore || state.hotspotRefreshLoading || pageWindow.previousOffset === null) return;
    const head = filteredItems.value.slice(0, 8).map((item) => String(item.id));
    if (!keys.some((key) => head.includes(String(key)))) return;
    const offset = pageWindow.previousOffset;
    if (offset === null) return;
    scrollingBackward = false;
    const queryVersion = hotspotListQueryVersion;
    state.loadingMore = true;
    clearFillPoll();
    try {
      const payload = await getHotspots(ideasQuery(offset));
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      applyItems(payload, "prepend", offset);
    } catch (error) {
      if (isCurrentHotspotListQuery(queryVersion)) notify.error(getErrorMessage(error, "灵感加载失败"));
    } finally {
      if (isCurrentHotspotListQuery(queryVersion)) state.loadingMore = false;
    }
  }

  async function refreshHotspotList(silent: boolean) {
    if (state.hotspotRefreshLoading || state.loadingMore) return null;
    state.hotspotRefreshLoading = true;
    clearFillPoll();
    const queryVersion = hotspotListQueryVersion;
    const requestQueryKey = hotspotQueryKey();
    try {
      const offset = pageWindow.firstOffset;
      const payload = await getHotspots(ideasQuery(offset));
      if (!isCurrentHotspotListQuery(queryVersion) || requestQueryKey !== hotspotQueryKey()) return null;
      applyItems(payload, "refresh", offset);
      scheduleFillPoll("refresh", offset, queryVersion);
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
      if (!silent) notify.error(getErrorMessage(error, "热点列表刷新失败"));
      return null;
    } finally {
      state.hotspotRefreshLoading = false;
    }
  }

  function refreshHotspots() {
    return refreshHotspotList(false);
  }

  function refreshHotspotsSilently() {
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
      applyItems(payload, "replace", Number(offset));
      scheduleFillPoll("replace", Number(offset), queryVersion);
      hotspotAutoRefresh.markRefreshed();
      observeLoader();
    } catch (error) {
      if (!isCurrentHotspotListQuery(queryVersion)) return;
      notify.error(getErrorMessage(error, "灵感换一批失败"));
    } finally {
      if (isCurrentHotspotListQuery(queryVersion)) state.shuffling = false;
    }
  }

  function checkScrollLoader() {
    scrollCheckFrame = 0;
    if (state.loading || state.loadingMore || !state.pagination.hasMore) return;
    const sentinel = loaderRef.value;
    if (sentinel) {
      const rect = sentinel.getBoundingClientRect();
      if (rect.top <= window.innerHeight + 560) loadMore();
      return;
    }
    const doc = document.documentElement;
    if (doc.scrollHeight - doc.scrollTop - window.innerHeight <= 700) loadMore();
  }

  function scheduleScrollLoader() {
    if (!scrollCheckFrame) scrollCheckFrame = window.requestAnimationFrame(checkScrollLoader);
  }

  function markIdeasScrollIntent() {
    hasUserScrolled = true;
    scheduleScrollLoader();
  }

  function handleIdeasScroll(event: Event) {
    const target = event.target instanceof HTMLElement ? event.target : document.scrollingElement || document.documentElement;
    const scrollTop = target.scrollTop;
    if (scrollTop !== previousScrollTop) scrollingBackward = scrollTop < previousScrollTop;
    previousScrollTop = scrollTop;
    if (hasUserScrolled && !scrollingBackward) scheduleScrollLoader();
  }

  function handleIdeasKeydown(event: KeyboardEvent) {
    if (["ArrowDown", "PageDown", "End", " "].includes(event.key)) markIdeasScrollIntent();
  }

  async function switchChannel(key: unknown) {
    let nextKey = String(key || "all");
    if (nextKey === "all" && activePlatformId.value !== undefined) {
      const preferred = preferredChannelForPlatform(activePlatformId.value);
      nextKey = preferred?.channelId === undefined ? "all" : `channel:${String(preferred.channelId)}`;
    }
    if (nextKey === activeChannel.value) return;
    const selected = platformChannelOptions.value.find((item) => item.key === nextKey);
    activeChannelId.value = selected?.scope === "channel" ? cleanId(selected.channelId) : undefined;
    if (selected?.scope === "channel" && selected.platformId !== undefined) {
      activePlatformId.value = cleanId(selected.platformId);
      activePlatformKey.value = String(selected.platformKey || "");
      activePlatform.value = `platform:${String(activePlatformId.value)}`;
    }
    activeChannel.value = nextKey;
    if (router?.replace) {
      await router.replace({ path: "/ideas", query: currentHotlistRouteQuery() });
    }
    await reloadFromFirstPage();
  }

  async function switchPlatform(key: unknown) {
    const nextKey = String(key || "all");
    if (nextKey === activePlatform.value) return;
    const selected = platformOptions.value.find((item) => item.key === nextKey);
    activePlatformId.value = selected?.scope === "platform" ? cleanId(selected.platformId) : undefined;
    activePlatformKey.value = selected?.scope === "platform" ? String(selected.platformKey || "") : "";
    activePlatform.value = nextKey;
    if (activePlatformId.value !== undefined) selectPlatformChannel(activePlatformId.value);
    else {
      activeChannelId.value = undefined;
      activeChannel.value = "all";
    }
    if (router?.replace) await router.replace({ path: "/ideas", query: currentHotlistRouteQuery() });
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
    previousScrollTop = 0;
    scrollingBackward = false;
    hotspotAutoRefresh.clear();
    clearFillPoll();
    pageWindow.clear();
    state.items = [];
    state.loadingMore = false;
    state.shuffling = false;
    state.filling = false;
    state.pagination = normalizePagination(null, 0, PAGE_SIZE);
    await loadInitial();
  }

  async function syncRouteFilters(filters: IdeasRouteFilters): Promise<boolean> {
    let nextChannelId = cleanId(filters.channelId);
    let nextPlatformId = cleanId(filters.platformId);
    let nextPlatformKey = String(filters.platformKey || "");
    let invalidRouteFilter = false;
    if (hotspotFiltersLoaded && nextPlatformId === undefined && nextPlatformKey) {
      const selectedPlatform = platformOptions.value.find((item) => item.platformKey === nextPlatformKey);
      nextPlatformId = cleanId(selectedPlatform?.platformId);
      if (nextPlatformId === undefined) {
        nextPlatformKey = "";
        invalidRouteFilter = true;
      }
    }
    if (hotspotFiltersLoaded && nextChannelId !== undefined) {
      const selectedChannel = sourceChannelOptions.value.find((item) => idMatches(item.channelId, nextChannelId));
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
      const selectedPlatform = platformOptions.value.find((item) => idMatches(item.platformId, nextPlatformId));
      if (selectedPlatform) {
        nextPlatformKey = String(selectedPlatform.platformKey || "");
        nextChannelId = cleanId(preferredChannelForPlatform(nextPlatformId)?.channelId);
      } else {
        nextPlatformId = undefined;
        nextPlatformKey = "";
        invalidRouteFilter = true;
      }
    }
    const nextChannel = nextChannelId === undefined ? String(filters.channelKey || "all") : `channel:${String(nextChannelId)}`;
    const nextPlatform = nextPlatformId === undefined ? nextPlatformKey || "all" : `platform:${String(nextPlatformId)}`;
    const changed = String(activeChannelId.value ?? "") !== String(nextChannelId ?? "")
      || String(activePlatformId.value ?? "") !== String(nextPlatformId ?? "")
      || activeChannel.value !== nextChannel
      || activePlatform.value !== nextPlatform;
    if (!changed && !invalidRouteFilter) return false;
    activeChannelId.value = nextChannelId;
    activeChannel.value = nextChannel;
    activePlatformId.value = nextPlatformId;
    activePlatformKey.value = nextPlatformKey;
    activePlatform.value = nextPlatform;
    if (hotspotFiltersLoaded && nextChannelId !== undefined) {
      const selectedChannel = sourceChannelOptions.value.find((item) => idMatches(item.channelId, nextChannelId));
      if (selectedChannel?.platformId !== undefined) {
        activePlatformId.value = cleanId(selectedChannel.platformId);
        activePlatformKey.value = String(selectedChannel.platformKey || "");
        activePlatform.value = `platform:${String(activePlatformId.value)}`;
      }
    } else if (hotspotFiltersLoaded && nextPlatformId !== undefined) {
      selectPlatformChannel(nextPlatformId);
    }
    if (router?.replace && (invalidRouteFilter || (activePlatformId.value !== undefined && activeChannelId.value !== undefined && cleanId(filters.channelId) === undefined))) {
      await router.replace({ path: "/ideas", query: currentHotlistRouteQuery() });
    }
    await reloadFromFirstPage();
    return true;
  }

  async function observeLoader() {
    await nextTick();
    if (!observer) return;
    observer.disconnect();
    if (state.pagination.hasMore && loaderRef.value) observer.observe(loaderRef.value);
  }

  onMounted(async () => {
    hasUserScrolled = false;
    if (typeof IntersectionObserver !== "undefined") {
      observer = new IntersectionObserver(
        (entries) => {
          if (hasUserScrolled && entries.some((entry) => entry.isIntersecting)) loadMore();
        },
        { rootMargin: "360px" }
      );
    }
    window.addEventListener("wheel", markIdeasScrollIntent, { passive: true });
    window.addEventListener("touchmove", markIdeasScrollIntent, { passive: true });
    window.addEventListener("keydown", handleIdeasKeydown);
    window.addEventListener("scroll", handleIdeasScroll, { passive: true });
    document.addEventListener("scroll", handleIdeasScroll, { passive: true, capture: true });
    const isGlobalHotlist = activeChannelId.value === undefined
      && activePlatformId.value === undefined
      && !activePlatformKey.value
      && activeChannel.value === "all";
    if (isGlobalHotlist) await Promise.all([loadHotspotFilters(), loadInitial()]);
    else {
      await loadHotspotFilters();
      await loadInitial();
    }
  });

  onBeforeUnmount(() => {
    invalidateHotspotListQuery();
    observer?.disconnect();
    clearFillPoll();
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

  const dashboardStats = computed<IdeasDashboardStat[]>(() => [
    { label: "当前热点", value: String(state.pagination.total || state.items.length) },
    { label: "已加载", value: String(state.items.length) },
    {
      label: "可用平台",
      value: String(new Set(sourceChannelOptions.value.map((item) => String(item.platformId || "")).filter(Boolean)).size),
    },
  ]);

  return {
    activeChannel,
    activeChannelId,
    activeHeat,
    activeIndustry,
    activePlatform,
    activePlatformId,
    activePlatformKey,
    activeSort,
    activeType,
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
    openIdea,
    onHotspotWindowChange,
    pinnedIdeas,
    platformChannelOptions,
    platformOptions,
    publishedEnd,
    publishedStart,
    refreshHotspots,
    searchKeyword,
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
