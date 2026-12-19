<script setup lang="ts">
import "./InspirationWorkspaceView.css";
import { computed, onBeforeUnmount, onMounted, ref } from "vue";
import { useRoute, useRouter } from "vue-router";
import { ArrowUp, FolderInput, Trash2 } from "lucide-vue-next";

import { AppButton, AppConfirmModal, AppModal, AppSelect, AppTooltip } from "@/shared/ui";
import { appMessage as message } from "@/shared/lib/notification";
import IdeasRouteView from "../hotspot/ui/IdeasRouteView.vue";
import { savedViews, inspirationMenuPath, normalizeInspirationRoute } from "../model/route-state";
import { useInspirationFollowStore } from "../model/inspiration.follow.store";
import type { InspirationContentType, InspirationRouteType } from "../api";
import SubscriptionDiscoverView from "./SubscriptionDiscoverView.vue";
import SubscriptionWorkspace from "./SubscriptionWorkspace.vue";
import SubscriptionSettingsFields from "./SubscriptionSettingsFields.vue";
import type { InspirationSubscriptionSettings } from "../api";

const route = useRoute();
const router = useRouter();
const followStore = useInspirationFollowStore();
const moveModalOpen = ref(false);
const moveType = ref<InspirationContentType>("article");
const moveSettings = ref<InspirationSubscriptionSettings>({});
const subscriptionCategories = computed(() => [
  ...new Set(followStore.follows.map((item) => item.category || "").filter(Boolean)),
]);
const moveLoading = ref(false);
const cancelConfirmOpen = ref(false);
const cancelLoading = ref(false);
const showBackToTop = ref(false);
let inspirationScrollHost: HTMLElement | null = null;

const TYPE_OPTIONS = [
  { label: "文章", value: "article" },
  { label: "社交媒体", value: "social" },
  { label: "图片", value: "image" },
  { label: "音乐", value: "audio" },
  { label: "视频", value: "video" },
];

const routeState = computed(() => normalizeInspirationRoute(route.query, route.path));
const isHotlistView = computed(() => routeState.value.type === "hotlist" && routeState.value.view === "hotlist");
const isDiscoveryView = computed(() => routeState.value.view === "discover");
const isSubscriptionView = computed(() => routeState.value.view === "subscription");
const activeSubscriptionType = computed<InspirationContentType | "">(() => {
  if (routeState.value.subscriptionType) return routeState.value.subscriptionType;
  return routeState.value.type === "hotlist" ? "" : routeState.value.type;
});
const selectedChannel = computed(() =>
  followStore.follows.find(
    (item) =>
      item.followScene === "subscription" &&
      String(item.channelId || item.targetId) === String(routeState.value.channelId || "")
  )
);
const selectedSubscriptionPlatform = computed(() => {
  const platformId = String(routeState.value.platformId || "");
  if (!platformId || routeState.value.view !== "subscription") return null;
  const channels = followStore.follows.filter(
    (item) =>
      item.followScene === "subscription" &&
      String(item.platformId || "") === platformId &&
      (!activeSubscriptionType.value || item.inspirationType === activeSubscriptionType.value)
  );
  if (!channels.length) return null;
  return {
    name: channels[0]?.platformName || channels[0]?.name || "订阅平台",
  };
});
const pageTitle = computed(() => {
  if (routeState.value.savedView) return savedViews[routeState.value.savedView];
  if (isDiscoveryView.value) return "新增订阅";
  if (selectedChannel.value) return selectedChannel.value.name;
  if (selectedSubscriptionPlatform.value) return selectedSubscriptionPlatform.value.name;
  const labels: Record<InspirationRouteType, string> = {
    hotlist: "全部订阅",
    article: "文章订阅",
    social: "社交媒体订阅",
    image: "图片订阅",
    audio: "音乐订阅",
    video: "视频订阅",
  };
  return labels[routeState.value.type];
});
function contentType(value: unknown): InspirationContentType {
  const type = String(value || "");
  return ["article", "social", "image", "audio", "video"].includes(type) ? (type as InspirationContentType) : "article";
}

function openMoveModal() {
  if (!selectedChannel.value) return;
  moveType.value = contentType(selectedChannel.value.inspirationType);
  moveSettings.value = {
    customTitle: selectedChannel.value.customTitle || "",
    category: selectedChannel.value.category || "",
    isPrivate: Boolean(selectedChannel.value.isPrivate),
    hideFromTimeline: Boolean(selectedChannel.value.hideFromTimeline),
  };
  moveModalOpen.value = true;
}

async function confirmMoveSubscription() {
  const follow = selectedChannel.value;
  if (!follow) return;
  moveLoading.value = true;
  try {
    const moved = await followStore.updateSubscription(follow.followId, moveType.value, moveSettings.value);
    moveModalOpen.value = false;
    const keepHotlistType = routeState.value.type === "hotlist";
    await router.push({
      path: "/ideas",
      query: {
        type: keepHotlistType ? "hotlist" : moved.inspirationType,
        view: "subscription",
        channelId: String(moved.channelId || moved.targetId),
        ...(keepHotlistType ? { subscriptionType: moved.inspirationType } : {}),
      },
    });
    message.success("订阅设置已保存");
  } catch (error) {
    message.error(error instanceof Error ? error.message : "订阅分类更新失败");
  } finally {
    moveLoading.value = false;
  }
}

async function confirmCancelSubscription() {
  const follow = selectedChannel.value;
  if (!follow || cancelLoading.value) return;
  cancelLoading.value = true;
  try {
    await followStore.cancelFollow(follow.followId);
    cancelConfirmOpen.value = false;
    message.success("已取消订阅");
    await router.push(inspirationMenuPath(routeState.value.type, { view: "subscription" }));
  } catch (error) {
    message.error(error instanceof Error ? error.message : "取消订阅失败");
  } finally {
    cancelLoading.value = false;
  }
}

function updateBackToTopVisibility() {
  showBackToTop.value = Boolean(inspirationScrollHost && inspirationScrollHost.scrollTop > 320);
}

function scrollToTop() {
  inspirationScrollHost?.scrollTo({ top: 0, behavior: "smooth" });
}

onMounted(() => {
  void followStore.loadFollows().catch(() => undefined);
  inspirationScrollHost = document.querySelector<HTMLElement>(".studio-content");
  inspirationScrollHost?.addEventListener("scroll", updateBackToTopVisibility, { passive: true });
  updateBackToTopVisibility();
});

onBeforeUnmount(() => {
  inspirationScrollHost?.removeEventListener("scroll", updateBackToTopVisibility);
});
</script>

<template>
  <IdeasRouteView v-if="isHotlistView" />

  <main v-else class="inspiration-workspace">
    <header class="inspiration-workspace-head">
      <div class="inspiration-workspace-title">
        <div class="inspiration-workspace-title-line">
          <h1>{{ pageTitle }}</h1>
          <span v-if="selectedChannel?.customSource">自定义 RSS</span>
        </div>
      </div>

      <div v-if="isSubscriptionView && selectedChannel" class="inspiration-workspace-actions">
        <AppButton :icon="FolderInput" @click="openMoveModal">
          订阅设置
        </AppButton>
        <AppButton danger :icon="Trash2" @click="cancelConfirmOpen = true">
          取消订阅
        </AppButton>
      </div>
    </header>

    <SubscriptionWorkspace v-if="isSubscriptionView" />
    <SubscriptionDiscoverView v-else />

    <AppModal
      :open="moveModalOpen"
      title="订阅设置"
      :confirm-loading="moveLoading"
      ok-text="保存"
      @ok="confirmMoveSubscription"
      @update:open="moveModalOpen = $event"
    >
      <div class="inspiration-custom-form">
        <SubscriptionSettingsFields
          v-model="moveSettings"
          :categories="subscriptionCategories"
          :suggested-name="selectedChannel?.name"
        />
        <label>
          <span>订阅频道</span>
          <strong>{{ selectedChannel?.name }}</strong>
        </label>
        <label>
          <span>目标灵感类型</span>
          <AppSelect
            :value="moveType"
            :options="TYPE_OPTIONS"
            size="large"
            @update:value="moveType = contentType($event)"
          />
        </label>
      </div>
    </AppModal>

    <AppConfirmModal
      v-model:open="cancelConfirmOpen"
      title="取消订阅吗？"
      description="取消后，该频道不会继续出现在你的订阅列表中；频道目录和已有公共内容不会被删除。"
      target-label="订阅频道"
      :target="selectedChannel?.name || ''"
      ok-text="取消订阅"
      :confirm-loading="cancelLoading"
      @confirm="confirmCancelSubscription"
    />
  </main>

  <AppTooltip v-if="showBackToTop" title="回到顶部" placement="left">
    <AppButton
      class="inspiration-back-to-top"
      type="primary"
      size="icon"
      aria-label="回到顶部"
      @click="scrollToTop"
    >
      <ArrowUp aria-hidden="true" />
    </AppButton>
  </AppTooltip>
</template>
