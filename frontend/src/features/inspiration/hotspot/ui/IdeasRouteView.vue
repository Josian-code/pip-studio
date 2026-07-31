<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute, useRouter } from "vue-router";
import { appMessage as message } from "@/shared/lib/notification";

import IdeasPageView from "./IdeasPageView.vue";
import { useIdeasPageRuntime } from "../model/runtime/useIdeasPageRuntime";
import { useInspirationStore } from "../../model/inspiration.store";
import type { InspirationFollow, InspirationTargetId } from "../../api";

const router = useRouter();
const route = useRoute();
const inspirationStore = useInspirationStore();
const followLoadingTarget = ref("");
const {
  activeChannel,
  activeIndustry,
  activePlatform,
  activeSort,
  hasItems,
  heatLabel,
  heatSourceLabel,
  ideaColumns,
  ideaImage,
  ideaTags,
  ideaTime,
  ideaTitle,
  ideaUrl,
  industryOptions,
  loaderRef,
  closeHotspotDetail,
  generateHotspotExpansion,
  ensureHotspotSourceContent,
  loadHotspotSource,
  openIdea,
  openHotspotExpansion,
  openHotspotDetail,
  platformChannelOptions,
  platformOptions,
  previewHotspotArticle,
  publishedEnd,
  publishedStart,
  refreshHotspots,
  searchKeyword,
  selectHotspotExpansionItem,
  sourceLabel,
  state,
  syncRouteFilters,
  switchChannel,
  switchIndustry,
  switchPlatform,
  switchSort,
  submitSearch,
} = useIdeasPageRuntime({
  initialPlatformId: String(route.query["platformId"] || ""),
  initialChannelId: String(route.query["channelId"] || ""),
  initialPlatformKey: String(route.query["platformKey"] || ""),
  initialChannelKey: String(route.query["channelKey"] || "all"),
  router,
  notify: message,
});

const routeFilters = computed(() => ({
  channelId: String(route.query["channelId"] || "") || undefined,
  channelKey: String(route.query["channelKey"] || "") || undefined,
  platformId: String(route.query["platformId"] || "") || undefined,
  platformKey: String(route.query["platformKey"] || "") || undefined,
}));

watch(
  routeFilters,
  (nextFilters) => {
    void syncRouteFilters(nextFilters);
  },
  { deep: true }
);

const activeChannelOption = computed(() => {
  const routeChannelId = String(route.query["channelId"] || "");
  if (routeChannelId) {
    return platformChannelOptions.value.find(
      (item) => String(item.channelId || "") === routeChannelId
    );
  }
  return platformChannelOptions.value.find((item) => item.key === activeChannel.value);
});
const activePlatformOption = computed(() => {
  const routePlatformId = String(route.query["platformId"] || "");
  if (routePlatformId) {
    return platformOptions.value.find(
      (item) => String(item.platformId || "") === routePlatformId
    );
  }
  if (activeChannelOption.value?.platformId !== undefined) {
    return platformOptions.value.find(
      (item) => String(item.platformId || "") === String(activeChannelOption.value?.platformId)
    );
  }
  return platformOptions.value.find((item) => item.key === activePlatform.value);
});
const activePlatformFollow = computed(() =>
  findFollow("platform", activePlatformOption.value?.platformId)
);

const ideasPageProps = computed(() => ({
  activeChannel: activeChannel.value,
  activeIndustry: activeIndustry.value,
  activePlatform: activePlatform.value,
  activeSort: activeSort.value,
  channelOptions: platformChannelOptions.value,
  hasItems: hasItems.value,
  heatLabel,
  heatSourceLabel,
  ideaColumns: ideaColumns.value,
  ideaImage,
  ideaTags,
  ideaTime,
  ideaTitle,
  ideaUrl,
  industryOptions: industryOptions.value,
  platformFollowAvailable: Boolean(activePlatformOption.value?.platformId),
  platformFollowed: Boolean(activePlatformFollow.value),
  platformFollowLoading: followLoadingTarget.value === "platform",
  platformFollowLabel: activePlatformOption.value?.platformName || "",
  platformOptions: platformOptions.value,
  publishedEnd: publishedEnd.value,
  publishedStart: publishedStart.value,
  searchKeyword: searchKeyword.value,
  sourceLabel,
  state,
}));

function findFollow(targetType: "platform" | "channel", targetId: InspirationTargetId | undefined) {
  if (targetId === undefined) return undefined;
  return inspirationStore.follows.find(
    (item) =>
      item.followScene === "hotlist" &&
      item.targetType === targetType &&
      String(item.targetId) === String(targetId)
  );
}

async function toggleHotlistFollow() {
  const targetId = activePlatformOption.value?.platformId;
  if (targetId === undefined || followLoadingTarget.value) return;
  followLoadingTarget.value = "platform";
  try {
    const follow: InspirationFollow | undefined = activePlatformFollow.value;
    if (follow) {
      await inspirationStore.cancelFollow(follow.followId);
      message.success("已取消收藏平台");
    } else {
      await inspirationStore.followTarget("platform", targetId, "hotlist", "hotlist");
      message.success("已收藏平台");
    }
  } catch (error) {
    message.error(error instanceof Error ? error.message : "收藏操作失败");
  } finally {
    followLoadingTarget.value = "";
  }
}

function setLoaderElement(element: HTMLElement | null) {
  loaderRef.value = element;
}

</script>

<template>
  <IdeasPageView
    v-bind="ideasPageProps"
    @close-hotspot-detail="closeHotspotDetail"
    @generate-hotspot-expansion="generateHotspotExpansion"
    @open-idea="openIdea"
    @open-hotspot-expansion="openHotspotExpansion"
    @open-hotspot-detail="openHotspotDetail"
    @preview-hotspot-article="previewHotspotArticle"
    @select-hotspot-source="loadHotspotSource"
    @fetch-hotspot-source-content="ensureHotspotSourceContent"
    @refresh-hotspots="refreshHotspots"
    @select-hotspot-expansion-item="selectHotspotExpansionItem"
    @set-loader-element="setLoaderElement"
    @switch-channel="switchChannel"
    @switch-industry="switchIndustry"
    @switch-platform="switchPlatform"
    @switch-sort="switchSort"
    @toggle-platform-follow="toggleHotlistFollow"
    @submit-search="submitSearch"
  />
</template>
