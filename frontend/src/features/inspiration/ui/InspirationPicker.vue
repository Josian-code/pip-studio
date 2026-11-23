<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRouter } from "vue-router";
import { useInfiniteScroll } from "@vueuse/core";
import { ArrowLeft, Search } from "lucide-vue-next";
import { AppButton, AppInput, AppSelect } from "@/shared/ui";
import { ideaTypeLabel } from "@/entities/inspiration";
import type { CreationHotspotItem, InspirationCreationSubscriptionItem } from "../api/creation-subscription.api";
import type { HotspotFilterPayload } from "../hotspot/api";
import { normalizeInspirationRoute, type InspirationRouteState } from "../model/route-state";
import { useInspirationFollowStore } from "../model/inspiration.follow.store";
import InspirationMenuPanel from "./InspirationMenuPanel.vue";
import InspirationSourceCard from "./InspirationSourceCard.vue";
import InspirationSourceDetail from "./InspirationSourceDetail.vue";
import BoundedVirtualFeed from "./feed/BoundedVirtualFeed.vue";

const props = defineProps<{
  workspaceId: string;
  navigation: InspirationRouteState;
  subscriptions: InspirationCreationSubscriptionItem[];
  hotspots: CreationHotspotItem[];
  filters: HotspotFilterPayload;
  filterError: string;
  industry: string;
  channel: string;
  keyword: string;
  loading: boolean;
  error: string;
  hasMore: boolean;
  disabled: boolean;
}>();
const emit = defineEmits<{
  navigate: [navigation: InspirationRouteState];
  search: [keyword: string];
  filter: [field: "industry" | "channel", value: string];
  retryFilters: [];
  loadMore: [];
  retry: [];
  selectSubscription: [item: InspirationCreationSubscriptionItem];
  selectHotspot: [item: CreationHotspotItem];
}>();
const router = useRouter();
const follows = useInspirationFollowStore();
const viewport = ref<HTMLElement | null>(null);
const inspected = ref<CreationHotspotItem | InspirationCreationSubscriptionItem | null>(null);
watch(() => props.workspaceId, () => { inspected.value = null; });
const keyword = ref(props.keyword);
const hotlist = computed(() => props.navigation.view === "hotlist");
const items = computed(() => hotlist.value ? props.hotspots : props.subscriptions);
const selectedFollow = computed(() => follows.follows.find((item) => props.navigation.channelId
  ? String(item.channelId || item.targetId) === props.navigation.channelId
  : props.navigation.platformId && String(item.platformId || item.targetId) === props.navigation.platformId));
const title = computed(() => selectedFollow.value?.name || (hotlist.value ? "全部热榜"
  : props.navigation.type === "hotlist" ? "全部订阅" : ideaTypeLabel({ contentType: props.navigation.type })));
const enabledChannels = computed(() => props.filters.channels.filter((item) => item.enabled !== false));
const platformOptions = computed(() => [
  { label: "全部平台", value: "" },
  ...Array.from(new Map(enabledChannels.value.filter((item) => item.platformId).map((item) => [String(item.platformId), {
    label: item.platformName || item.platformKey || "未命名平台", value: String(item.platformId),
  }])).values()),
]);
const channelOptions = computed(() => [
  { label: "全部榜单", value: "" },
  ...enabledChannels.value.filter((item) => item.key && (!props.navigation.platformId
    || String(item.platformId) === props.navigation.platformId))
    .map((item) => ({ label: [item.platformName, item.label || item.key].filter(Boolean).join(" · "), value: item.key! })),
]);
const industryOptions = computed(() => [
  { label: "全部分类", value: "" },
  ...props.filters.industries.filter((item) => item.key && item.enabled !== false)
    .map((item) => ({ label: item.label || item.key!, value: item.key! })),
]);
watch(() => props.keyword, (value) => { keyword.value = value; });
watch(() => [props.navigation, props.industry, props.channel, props.keyword], () => {
  viewport.value?.scrollTo?.({ top: 0 });
});
useInfiniteScroll(viewport, () => emit("loadMore"), {
  distance: 160,
  canLoadMore: () => !inspected.value && props.hasMore && !props.loading && !props.error && !props.disabled,
});
function navigate(path: string) {
  const resolved = router.resolve(path);
  emit("navigate", normalizeInspirationRoute(resolved.query, resolved.path));
}
function select(item: CreationHotspotItem | InspirationCreationSubscriptionItem) {
  if (props.disabled) return;
  if ("hotspotItemId" in item) emit("selectHotspot", item);
  else emit("selectSubscription", item);
}
function itemId(item: CreationHotspotItem | InspirationCreationSubscriptionItem) {
  return "hotspotItemId" in item ? item.hotspotItemId : item.itemId;
}
</script>

<template>
  <div v-show="!inspected" class="inspiration-picker">
    <aside class="inspiration-picker-sidebar" aria-label="灵感导航">
      <InspirationMenuPanel :workspace-id="workspaceId" :navigation="navigation" selection-only @nav-click="navigate" />
      <p v-if="follows.followsLoading" role="status">正在读取收藏和订阅…</p>
      <div v-else-if="follows.followsError" role="alert">
        <p>{{ follows.followsError }}</p>
        <AppButton @click="follows.loadFollows(true).catch(() => undefined)">重新加载</AppButton>
      </div>
    </aside>
    <section class="inspiration-picker-main" aria-label="灵感内容">
      <header class="inspiration-picker-toolbar">
        <div class="inspiration-picker-heading"><h3>{{ title }}</h3><span>选择一条灵感用于本次创作</span></div>
        <form class="inspiration-picker-search" role="search" @submit.prevent="emit('search', keyword)">
          <AppInput v-model:value="keyword" aria-label="搜索灵感" placeholder="搜索当前内容" allow-clear />
          <AppButton html-type="submit" :icon="Search" :disabled="disabled">搜索</AppButton>
        </form>
        <div v-if="hotlist" class="inspiration-picker-filters">
          <AppSelect :value="navigation.platformId || ''" :options="platformOptions" aria-label="热榜平台"
            @change="emit('navigate', { type: 'hotlist', view: 'hotlist', platformId: String($event || '') || undefined })" />
          <AppSelect :value="channel" :options="channelOptions" aria-label="平台与榜单"
            @change="emit('filter', 'channel', String($event || ''))" />
          <AppSelect :value="industry" :options="industryOptions" aria-label="热榜分类"
            @change="emit('filter', 'industry', String($event || ''))" />
        </div>
        <p v-if="hotlist && filterError" role="alert">{{ filterError }}
          <AppButton type="link" @click="emit('retryFilters')">重新读取分类</AppButton>
        </p>
      </header>
      <div ref="viewport" class="inspiration-picker-results" data-feed-scroll :aria-busy="loading">
        <BoundedVirtualFeed :items="items" :item-key="itemId" :estimate-size="150" :gap="12"
          class-name="inspiration-picker-list">
          <template #default="{ item }">
            <InspirationSourceCard :workspace-id="workspaceId" :preview="item" :disabled="disabled" selectable inspect-externally
              :source="'hotspotItemId' in item ? { hotspotItemId: item.hotspotItemId } : { channelItemId: item.itemId }"
              @select="select(item)" @inspect="inspected = item" />
          </template>
        </BoundedVirtualFeed>
        <div v-if="error" class="inspiration-picker-state" role="alert">
          <p>{{ error }}</p><AppButton @click="emit('retry')">重新加载</AppButton>
        </div>
        <p v-else-if="loading" class="inspiration-picker-state" role="status">正在读取灵感…</p>
        <p v-else-if="!items.length" class="inspiration-picker-state" role="status">
          {{ keyword || industry || channel ? '当前筛选下没有内容，试试清空搜索或切换分类。'
            : hotlist ? '当前热榜暂无内容，可以浏览其他平台。' : '当前订阅暂无内容，可以切换其他类型或浏览全部热榜。' }}
        </p>
        <p v-else class="inspiration-picker-state" role="status">{{ hasMore ? '向下滚动加载更多' : '已显示全部内容' }}</p>
      </div>
    </section>
  </div>
  <InspirationSourceDetail v-if="inspected" :workspace-id="workspaceId" :preview="inspected"
    :source="'hotspotItemId' in inspected ? { hotspotItemId: inspected.hotspotItemId } : { channelItemId: inspected.itemId }"
    selectable :disabled="disabled" @select="select(inspected)">
    <template #navigation>
      <AppButton :icon="ArrowLeft" @click="inspected = null">返回列表</AppButton>
    </template>
  </InspirationSourceDetail>
</template>

<style src="./InspirationPicker.css"></style>
<style src="./InspirationWorkspaceView.css"></style>
