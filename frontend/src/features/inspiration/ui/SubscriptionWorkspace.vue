<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import {
  RefreshCw,
  Search,
} from "lucide-vue-next";

import { AppAlert, AppButton, AppInput } from "@/shared/ui";
import {
  inspirationPath,
  normalizeInspirationRoute,
  subscriptionTypeForRoute,
} from "../model/route-state";
import { useInspirationStore } from "../model/inspiration.store";
import { useInfiniteScrollLoader } from "../model/useInfiniteScrollLoader";
import { useVisibleAutoRefresh } from "../model/useVisibleAutoRefresh";
import type { InspirationImageMediaItem, InspirationSubscriptionItem } from "../api";
import ArticleSubscriptionFeed from "./feed/ArticleSubscriptionFeed.vue";
import AudioSubscriptionFeed from "./feed/AudioSubscriptionFeed.vue";
import ImageSubscriptionFeed from "./feed/ImageSubscriptionFeed.vue";
import SocialSubscriptionFeed from "./feed/SocialSubscriptionFeed.vue";
import VideoSubscriptionFeed from "./feed/VideoSubscriptionFeed.vue";
import InspirationContentDetailDrawer from "./content/InspirationContentDetailDrawer.vue";

const route = useRoute();
const router = useRouter();
const inspirationStore = useInspirationStore();
const keyword = ref("");
const workspaceRef = ref<HTMLElement | null>(null);
const SUBSCRIPTION_AUTO_REFRESH_INTERVAL_MS = 30_000;
const SUBSCRIPTION_AUTO_REFRESH_TOP_THRESHOLD_PX = 96;
const SUBSCRIPTION_PAGE_SIZE = 30;
let appliedTimelineQueryKey = "";
const {
  loaderRef,
  refreshObserver,
  resetScrollIntent,
} = useInfiniteScrollLoader({
  canLoadMore: () => workspaceHasMore.value,
  isLoading: () => workspaceLoading.value || workspaceRefreshing.value,
  loadMore: loadMoreTimeline,
});

const routeState = computed(() => normalizeInspirationRoute(route.query, route.path));
const selectedChannel = computed(() =>
  inspirationStore.follows.find(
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
const activeFeedComponent = computed(() => ({
  article: ArticleSubscriptionFeed,
  audio: AudioSubscriptionFeed,
  image: ArticleSubscriptionFeed,
  social: SocialSubscriptionFeed,
  video: VideoSubscriptionFeed,
}[subscriptionType.value || "article"]));
const workspaceItems = computed(() => imageWorkspace.value
  ? inspirationStore.imageTimeline
  : inspirationStore.timeline);
const workspaceLoading = computed(() => imageWorkspace.value
  ? inspirationStore.imageTimelineLoading
  : inspirationStore.timelineLoading);
const workspaceRefreshing = computed(() => imageWorkspace.value
  ? inspirationStore.imageTimelineRefreshing
  : inspirationStore.timelineRefreshing);
const workspaceHasMore = computed(() => imageWorkspace.value
  ? inspirationStore.imageTimelineHasMore
  : inspirationStore.timelineHasMore);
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
  const queryKey = JSON.stringify(query);
  appliedTimelineQueryKey = queryKey;
  const page = imageWorkspace.value
    ? await inspirationStore.loadImageTimeline(query).catch(() => undefined)
    : await inspirationStore.loadTimeline(query).catch(() => undefined);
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
    await inspirationStore.refreshImageTimeline(timelineQuery(), { silent }).catch(() => undefined);
  } else {
    await inspirationStore.refreshTimeline(timelineQuery(), { silent }).catch(() => undefined);
  }
  if (!silent) {
    subscriptionAutoRefresh.markRefreshed();
  }
  await refreshObserver();
}

async function loadMoreTimeline() {
  if (
    workspaceLoading.value ||
    workspaceRefreshing.value ||
    !workspaceHasMore.value
  ) {
    return;
  }
  if (imageWorkspace.value) {
    await inspirationStore.loadMoreImageTimeline(timelineQuery()).catch(() => undefined);
  } else {
    await inspirationStore.loadMoreTimeline(timelineQuery()).catch(() => undefined);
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
  if (!url) return;
  window.open(url, "_blank", "noopener,noreferrer");
}

function openTopicExpansion(item: InspirationSubscriptionItem | InspirationImageMediaItem) {
  const url = sourceUrl(item);
  void router.push({
    path: "/articles/new",
    query: {
      sourceType: url ? "link" : "title",
      title: item.title,
      ...(url ? { sourceUrl: url } : {}),
      ...(item.summary ? { summary: item.summary } : {}),
    },
  });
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
      inspirationStore.clearSubscriptionDetail();
      return;
    }
    const loaded = await inspirationStore.loadSubscriptionDetail(itemId).catch(() => null);
    if (loaded) {
      await inspirationStore.markItemRead(loaded.channelId, loaded.itemId).catch(() => undefined);
    }
    if (
      loaded
      && ["article", "social"].includes(loaded.inspirationType)
      && ["partial", "failed"].includes(loaded.contentStatus)
      && sourceUrl(loaded)
    ) {
      void inspirationStore.ensureSubscriptionContent(loaded.itemId).catch(() => undefined);
    }
  },
  { immediate: true }
);
</script>

<template>
  <section ref="workspaceRef" class="inspiration-subscription-view">
    <section class="inspiration-filter-panel" aria-label="订阅筛选">
      <div class="inspiration-search-line">
        <span class="inspiration-filter-label">搜索</span>
        <div class="inspiration-search-control studio-workspace-search-group">
          <label class="inspiration-search studio-workspace-search">
            <Search aria-hidden="true" />
            <AppInput
              v-model:value="keyword"
              type="search"
              placeholder="搜索订阅标题、作者或摘要"
              aria-label="搜索订阅内容"
              @keydown.enter.prevent="loadTimeline"
            />
          </label>
          <AppButton
            type="primary"
            class="inspiration-search-action studio-workspace-button-4char"
            @click="loadTimeline"
          >
            搜索
          </AppButton>
        </div>
      </div>
    </section>

    <AppAlert
      v-if="inspirationStore.timelineError"
      type="error"
      show-icon
      :message="inspirationStore.timelineError"
    />
    <section
      class="inspiration-result-section"
      aria-label="订阅结果"
      :aria-busy="workspaceLoading || workspaceRefreshing"
    >
      <header class="inspiration-result-head">
        <div>
          <span>{{ resultLabel }}</span>
          <strong>
            {{
              workspaceLoading && !workspaceItems.length
                ? " "
                : workspaceItems.length
                  ? `${workspaceItems.length} 条`
                  : "暂无结果"
            }}
          </strong>
        </div>
        <AppButton
          size="small"
          :loading="workspaceLoading || workspaceRefreshing"
          @click="refreshTimeline()"
        >
          <RefreshCw aria-hidden="true" />
          刷新列表
        </AppButton>
      </header>

      <ImageSubscriptionFeed
        v-if="imageWorkspace && inspirationStore.imageTimeline.length"
        :items="inspirationStore.imageTimeline"
        @expand="openTopicExpansion"
        @open="openFeedItem"
        @original="openOriginal"
      />

      <component
        :is="activeFeedComponent"
        v-else-if="!imageWorkspace && inspirationStore.timeline.length"
        :items="inspirationStore.timeline"
        @expand="openTopicExpansion"
        @open="openFeedItem"
        @original="openOriginal"
      />

      <section
        v-else-if="!workspaceLoading && !workspaceRefreshing && !workspaceHasMore"
        class="inspiration-empty"
      >
        <strong>还没有订阅内容</strong>
        <p>当前频道尚未采集到内容，可以调整搜索词，或从左侧菜单新增订阅。</p>
      </section>

      <div
        v-if="workspaceHasMore"
        ref="loaderRef"
        class="inspiration-infinite-sentinel"
        aria-live="polite"
      >
        <span v-if="workspaceLoading">正在加载更多订阅</span>
      </div>
    </section>

    <InspirationContentDetailDrawer
      v-model:open="detailOpen"
      :detail="inspirationStore.subscriptionDetail"
      :error="inspirationStore.subscriptionDetailError"
      :loading="inspirationStore.subscriptionDetailLoading"
      :content-error="inspirationStore.subscriptionContentError"
      :content-loading="inspirationStore.subscriptionContentFetching"
      @fetch-content="(itemId) => inspirationStore.ensureSubscriptionContent(itemId)"
    />
  </section>
</template>
