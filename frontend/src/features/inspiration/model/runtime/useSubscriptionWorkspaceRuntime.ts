import { computed, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";

import type { InspirationImageMediaItem, InspirationSubscriptionItem } from "../../api";
import { SUBSCRIPTION_PAGE_SIZE, useInspirationFollowStore } from "../inspiration.follow.store";
import { useInspirationSubscriptionStore } from "../inspiration.subscription.store";
import {
  inspirationPath,
  normalizeInspirationRoute,
  subscriptionTypeForRoute,
} from "../route-state";
import { useInfiniteScrollLoader } from "../useInfiniteScrollLoader";
import { useActiveMediaController } from "../useActiveMediaController";
import { socialFeedKey } from "../feed-presentation";
import { useVisibleAutoRefresh } from "../useVisibleAutoRefresh";

const SUBSCRIPTION_AUTO_REFRESH_INTERVAL_MS = 30_000;
const SUBSCRIPTION_AUTO_REFRESH_TOP_THRESHOLD_PX = 96;

export function useSubscriptionWorkspaceRuntime() {
  const route = useRoute();
  const router = useRouter();
  const { deactivateVideo } = useActiveMediaController();
  const followStore = useInspirationFollowStore();
  const subscriptionStore = useInspirationSubscriptionStore();
  const keyword = ref("");
  const unreadOnly = ref(false);
  const savedView = computed(() => routeState.value.savedView);
  const workspaceRef = ref<HTMLElement | null>(null);
  let appliedTimelineQueryKey = "";
  let initialReadDeadline = 0;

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
  function matches(item: InspirationSubscriptionItem | InspirationImageMediaItem) {
    if (unreadOnly.value && !item.unread) return false;
    if (savedView.value === "starred") return item.starred;
    if (savedView.value === "later") return item.readLater;
    if (savedView.value === "notes") return Boolean(item.note);
    return true;
  }
  const feedItems = computed(() => subscriptionStore.timeline.filter(matches));
  const imageItems = computed(() => subscriptionStore.imageTimeline.filter(matches));
  const workspaceItems = computed(() => imageWorkspace.value ? imageItems.value : feedItems.value);
  const unreadIds = computed(() => Array.from(new Set(workspaceItems.value
    .filter(item => item.unread && !item.archived).map(item => String(item.itemId)))));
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
      `${subscriptionStore.workspaceKey}:${savedView.value || ""}:${routeState.value.type}:${subscriptionType.value}:${routeState.value.view}:${routeState.value.platformId || ""}:${routeState.value.channelId || ""}`
  );
  const detailOpen = computed({
    get: () => Boolean(routeState.value.itemId),
    set: (open: boolean) => {
      if (!open) closeDetail();
    },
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
      ...(unreadOnly.value ? { unreadOnly: true } : {}),
      ...(savedView.value ? { savedView: savedView.value } : {}),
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
    const initial = followStore.firstPage;
    followStore.firstPage = null;
    const batch = initial && initial.channelId === String(query.channelId) && initial.type === query.inspirationType
      && !query.savedView && !query.unreadOnly && !query.keyword && !query.platformId ? initial : null;
    const page = imageWorkspace.value
      ? await subscriptionStore.loadImageTimeline(query, batch?.type === "image" ? batch.page : undefined).catch(() => undefined)
      : await subscriptionStore.loadTimeline(query, batch && batch.type !== "image" ? batch.page : undefined).catch(() => undefined);
    if (page && JSON.stringify(query) === timelineQueryKey()) {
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
      : subscriptionType.value === "social" && "inspirationType" in item
        ? String(socialFeedKey(item)) === firstKey : String(item.itemId) === firstKey);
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
    delayMs: () => routeState.value.channelId && !keyword.value.trim() && !workspaceItems.value.length
      && Date.now() < initialReadDeadline ? 2_000 : SUBSCRIPTION_AUTO_REFRESH_INTERVAL_MS,
    refresh: () => refreshTimeline(true),
  });

  async function openFeedItem(item: InspirationSubscriptionItem | InspirationImageMediaItem) {
    deactivateVideo();
    await router.push(
      inspirationPath(
        routeState.value.type,
        "subscription",
        routeState.value.channelId,
        item.itemId,
        routeState.value.platformId,
        routeState.value.subscriptionType,
        savedView.value
      )
    );
  }

  function closeDetail() {
    if (!routeState.value.itemId) return;
    void router.push(
      inspirationPath(
        routeState.value.type,
        "subscription",
        routeState.value.channelId,
        undefined,
        routeState.value.platformId,
        routeState.value.subscriptionType,
        savedView.value
      )
    );
  }

  function sourceUrl(item: InspirationSubscriptionItem | InspirationImageMediaItem) {
    return String(item.sourceUrl || item.canonicalUrl || "").trim();
  }

  function openOriginal(item: InspirationSubscriptionItem | InspirationImageMediaItem) {
    const url = sourceUrl(item);
    if (/^https?:\/\//i.test(url)) window.open(url, "_blank", "noopener,noreferrer");
  }

  watch(unreadOnly, loadTimeline);
  watch(
    () => workspaceItems.value.length,
    async count => {
      if (!count && workspaceHasMore.value && !workspaceLoading.value) await loadMoreTimeline();
    },
    { flush: "post" }
  );
  watch(
    timelineRouteKey,
    async () => {
      keyword.value = "";
      initialReadDeadline = Date.now() + 20_000;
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
      if (loaded?.channelId && String(loaded.itemId) === String(routeState.value.itemId)) {
        await subscriptionStore.markItemRead(loaded.channelId, loaded.itemId).catch(() => undefined);
      }
    },
    { immediate: true }
  );

  return {
    unreadOnly,
    savedView,
    unreadIds,
    markResultsRead: () => subscriptionStore.markAllRead(routeState.value.channelId, unreadIds.value),
    keyword,
    feedItems,
    imageItems,
    workspaceRef,
    subscriptionStore,
    subscriptionType,
    imageWorkspace,
    workspaceItems,
    workspaceLoading,
    workspaceRefreshing,
    workspaceHasMore,
    detailOpen,
    loaderRef,
    loadTimeline,
    refreshTimeline,
    onFeedWindowChange,
    openFeedItem,
    openOriginal,
  };
}
