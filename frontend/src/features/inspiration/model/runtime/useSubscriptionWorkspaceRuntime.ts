import { computed, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";

import type { InspirationImageMediaItem, InspirationSubscriptionItem } from "../../api";
import { useInspirationFollowStore } from "../inspiration.follow.store";
import { useInspirationSubscriptionStore } from "../inspiration.subscription.store";
import {
  inspirationPath,
  normalizeInspirationRoute,
  subscriptionTypeForRoute,
} from "../route-state";
import { useInfiniteScrollLoader } from "../useInfiniteScrollLoader";
import { useVisibleAutoRefresh } from "../useVisibleAutoRefresh";

const SUBSCRIPTION_AUTO_REFRESH_INTERVAL_MS = 30_000;
const SUBSCRIPTION_AUTO_REFRESH_TOP_THRESHOLD_PX = 96;
const SUBSCRIPTION_PAGE_SIZE = 30;

export function useSubscriptionWorkspaceRuntime() {
  const route = useRoute();
  const router = useRouter();
  const followStore = useInspirationFollowStore();
  const subscriptionStore = useInspirationSubscriptionStore();
  const keyword = ref("");
  const workspaceRef = ref<HTMLElement | null>(null);
  let appliedTimelineQueryKey = "";

  const routeState = computed(() => normalizeInspirationRoute(route.query, route.path));
  const selectedChannel = computed(() =>
    followStore.follows.find(
      (item) =>
        item.followScene === "subscription" &&
        String(item.channelId || item.targetId) === String(routeState.value.channelId || "")
    )
  );
  const subscriptionType = computed(() =>
    routeState.value.subscriptionType
    || subscriptionTypeForRoute(selectedChannel.value?.inspirationType || "hotlist")
    || subscriptionTypeForRoute(routeState.value.type)
  );
  const imageWorkspace = computed(() => subscriptionType.value === "image");
  const workspaceItems = computed(() => imageWorkspace.value
    ? subscriptionStore.imageTimeline
    : subscriptionStore.timeline);
  const workspaceLoading = computed(() => imageWorkspace.value
    ? subscriptionStore.imageTimelineLoading
    : subscriptionStore.timelineLoading);
  const workspaceRefreshing = computed(() => imageWorkspace.value
    ? subscriptionStore.imageTimelineRefreshing
    : subscriptionStore.timelineRefreshing);
  const workspaceHasMore = computed(() => imageWorkspace.value
    ? subscriptionStore.imageTimelineHasMore
    : subscriptionStore.timelineHasMore);
  const timelineRouteKey = computed(
    () =>
      `${routeState.value.type}:${routeState.value.subscriptionType || ""}:${routeState.value.view}:${routeState.value.platformId || ""}:${routeState.value.channelId || ""}`
  );
  const detailOpen = computed({
    get: () => Boolean(routeState.value.itemId),
    set: (open: boolean) => {
      if (!open) closeDetail();
    },
  });
  const resultLabel = computed(() => {
    if (selectedChannel.value) return selectedChannel.value.name;
    if (routeState.value.platformId) {
      return workspaceItems.value[0]?.platformName || "平台订阅";
    }
    const labels = {
      article: "文章订阅",
      social: "社交媒体订阅",
      image: "图片订阅",
      audio: "音乐订阅",
      video: "视频订阅",
    };
    return labels[subscriptionType.value || "article"];
  });

  const {
    loaderRef,
    refreshObserver,
    resetScrollIntent,
  } = useInfiniteScrollLoader({
    canLoadMore: () => workspaceHasMore.value,
    isLoading: () => workspaceLoading.value || workspaceRefreshing.value,
    loadMore: loadMoreTimeline,
  });

  function timelineQuery() {
    return {
      inspirationType: subscriptionType.value,
      channelId: routeState.value.channelId,
      platformId: routeState.value.platformId,
      keyword: keyword.value.trim(),
      limit: SUBSCRIPTION_PAGE_SIZE,
    };
  }

  function timelineQueryKey() {
    return JSON.stringify(timelineQuery());
  }

  function isWorkspaceNearTop() {
    const scrollRoot = workspaceRef.value?.closest<HTMLElement>(".studio-content");
    return !scrollRoot || scrollRoot.scrollTop <= SUBSCRIPTION_AUTO_REFRESH_TOP_THRESHOLD_PX;
  }

  async function loadTimeline() {
    resetScrollIntent();
    const query = timelineQuery();
    appliedTimelineQueryKey = JSON.stringify(query);
    const page = imageWorkspace.value
      ? await subscriptionStore.loadImageTimeline(query).catch(() => undefined)
      : await subscriptionStore.loadTimeline(query).catch(() => undefined);
    if (page) {
      subscriptionAutoRefresh.markRefreshed();
    }
    await refreshObserver();
  }

  async function refreshTimeline(silent = false) {
    if (timelineQueryKey() !== appliedTimelineQueryKey) {
      await loadTimeline();
      return;
    }
    if (imageWorkspace.value) {
      await subscriptionStore.refreshImageTimeline(timelineQuery(), { silent }).catch(() => undefined);
    } else {
      await subscriptionStore.refreshTimeline(timelineQuery(), { silent }).catch(() => undefined);
    }
    if (!silent) {
      subscriptionAutoRefresh.markRefreshed();
    }
    await refreshObserver();
  }

  async function loadMoreTimeline() {
    if (workspaceLoading.value || workspaceRefreshing.value || !workspaceHasMore.value) {
      return;
    }
    if (imageWorkspace.value) {
      await subscriptionStore.loadMoreImageTimeline(timelineQuery()).catch(() => undefined);
    } else {
      await subscriptionStore.loadMoreTimeline(timelineQuery()).catch(() => undefined);
    }
  }

  function onFeedWindowChange(keys: Array<string | number>) {
    if (!keys.length || workspaceLoading.value || workspaceRefreshing.value) return;
    const firstKey = String(keys[0]);
    const index = workspaceItems.value.findIndex((item) => imageWorkspace.value
      ? `${item.itemId}:${(item as InspirationImageMediaItem).media.mediaKey}` === firstKey
      : String(item.itemId) === firstKey);
    if (index >= 0 && index < 15) {
      void subscriptionStore.restorePreviousWindow(imageWorkspace.value ? "imageTimeline" : "timeline");
    }
  }

  const subscriptionAutoRefresh = useVisibleAutoRefresh({
    canRefresh: () =>
      Boolean(appliedTimelineQueryKey) &&
      timelineQueryKey() === appliedTimelineQueryKey &&
      isWorkspaceNearTop() &&
      !workspaceLoading.value &&
      !workspaceRefreshing.value,
    delayMs: () => SUBSCRIPTION_AUTO_REFRESH_INTERVAL_MS,
    refresh: () => refreshTimeline(true),
  });

  async function openFeedItem(item: InspirationSubscriptionItem | InspirationImageMediaItem) {
    await router.push(
      inspirationPath(
        routeState.value.type,
        "subscription",
        routeState.value.channelId,
        item.itemId,
        routeState.value.platformId,
        routeState.value.subscriptionType
      )
    );
  }

  function closeDetail() {
    void router.push(
      inspirationPath(
        routeState.value.type,
        "subscription",
        routeState.value.channelId,
        undefined,
        routeState.value.platformId,
        routeState.value.subscriptionType
      )
    );
  }

  function sourceUrl(item: InspirationSubscriptionItem | InspirationImageMediaItem) {
    return String(item.sourceUrl || item.canonicalUrl || "").trim();
  }

  function openOriginal(item: InspirationSubscriptionItem | InspirationImageMediaItem) {
    const url = sourceUrl(item);
    if (url) window.open(url, "_blank", "noopener,noreferrer");
  }

  watch(
    timelineRouteKey,
    async () => {
      keyword.value = "";
      await loadTimeline();
    },
    { immediate: true }
  );

  watch(
    () => routeState.value.itemId,
    async (itemId) => {
      if (!itemId) {
        subscriptionStore.clearSubscriptionDetail();
        return;
      }
      const loaded = await subscriptionStore.loadSubscriptionDetail(itemId).catch(() => null);
      if (loaded) {
        await subscriptionStore.markItemRead(loaded.channelId, loaded.itemId).catch(() => undefined);
      }
    },
    { immediate: true }
  );

  return {
    keyword,
    workspaceRef,
    subscriptionStore,
    subscriptionType,
    imageWorkspace,
    workspaceItems,
    workspaceLoading,
    workspaceRefreshing,
    workspaceHasMore,
    detailOpen,
    resultLabel,
    loaderRef,
    loadTimeline,
    refreshTimeline,
    onFeedWindowChange,
    openFeedItem,
    openOriginal,
  };
}
