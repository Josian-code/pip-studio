<script setup lang="ts">
import SocialAccountAvatar from "./content/SocialAccountAvatar.vue";
import { computed, ref, watch } from "vue";
import { useRoute } from "vue-router";
import {
  BookOpenText,
  CheckCheck,
  ChevronRight,
  CirclePlus,
  Folder,
  FolderInput,
  Headphones,
  Image,
  Newspaper,
  Radio,
  Trash2,
  Video,
} from "lucide-vue-next";

import {
  AppButton,
  AppConfirmModal,
  AppContextMenu,
  AppMenu,
  AppMenuItem,
  AppTooltip,
  type AppContextMenuOption,
} from "@/shared/ui";
import { appMessage as message } from "@/shared/lib/notification";
import { PlatformAvatar } from "@/entities/platform";
import { inspirationMenuPath, normalizeInspirationRoute, type InspirationRouteState } from "../model/route-state";
import { useInspirationStore } from "../model/inspiration.store";
import { useInspirationFollowStore } from "../model/inspiration.follow.store";
import { useInspirationSubscriptionStore } from "../model/inspiration.subscription.store";
import { listInspirationSubscriptions, previewInspirationDiscoveryChannel } from "../api";
import type {
  InspirationContentType,
  InspirationFollow,
  InspirationRouteType,
  InspirationSubscriptionItem,
  InspirationTargetId,
} from "../api";
import SubscriptionTypePreviewModal from "./SubscriptionTypePreviewModal.vue";
import SubscriptionSettingsFields from "./SubscriptionSettingsFields.vue";
import type { InspirationSubscriptionSettings } from "../api";
import { normalizeSubscriptionType } from "./subscription-type-options";

interface SubscriptionPlatformGroup {
  channelCount: number;
  channelId?: InspirationTargetId | undefined;
  channels: InspirationFollow[];
  customSource: boolean;
  category?: string | undefined;
  iconSourceUrl?: string | undefined;
  key: string;
  name: string;
  platformId?: InspirationTargetId | undefined;
  platformLogoSourceUrl?: string | undefined;
  sourceScope?: string | undefined;
  unreadCount: number;
}

const props = defineProps<{
  workspaceId?: InspirationTargetId | null | undefined;
  navigation?: InspirationRouteState | undefined;
  selectionOnly?: boolean;
}>();

const emit = defineEmits<{
  "nav-click": [path: string];
}>();

const route = useRoute();
const inspirationStore = useInspirationStore();
const followStore = useInspirationFollowStore();
const subscriptionStore = useInspirationSubscriptionStore();
const expandedSubscriptionGroups = ref<Set<string>>(new Set());
const selectedSubscription = ref<InspirationFollow | null>(null);
const moveModalOpen = ref(false);
const moveType = ref<InspirationContentType>("article");
const moveSettings = ref<InspirationSubscriptionSettings>({});
const categories = computed(() => [...new Set(followStore.follows.map((item) => item.category || "").filter(Boolean))]);
const movePreviewItems = ref<InspirationSubscriptionItem[]>([]);
const movePreviewLoading = ref(false);
const movePreviewError = ref("");
const cancelConfirmOpen = ref(false);
const subscriptionActionLoading = ref(false);
const inspirationRoute = computed(() => props.navigation ?? normalizeInspirationRoute(route.query, route.path));

const inspirationTypeItems = [
  { key: "hotlist", label: "全部热榜", icon: Newspaper },
  { key: "article", label: "文章", icon: BookOpenText },
  { key: "social", label: "社交媒体", icon: Radio },
  { key: "image", label: "图片", icon: Image },
  { key: "audio", label: "音乐", icon: Headphones },
  { key: "video", label: "视频", icon: Video },
] satisfies Array<{ key: InspirationRouteType; label: string; icon: unknown }>;

const hotlistFollows = computed(() =>
  followStore.follows.filter((item) => item.followScene === "hotlist" && item.targetType === "platform")
);
const visibleSubscriptionFollows = computed(() => {
  const type = inspirationRoute.value.type;
  return followStore.follows.filter(
    (item) => item.followScene === "subscription" && (type === "hotlist" || item.inspirationType === type)
  );
});
const totalSubscriptionUnread = computed(() =>
  visibleSubscriptionFollows.value
    .filter((item) => !item.hideFromTimeline)
    .reduce((total, item) => total + Number(item.unreadCount || 0), 0)
);
function buildSubscriptionPlatformGroups(follows: InspirationFollow[]): SubscriptionPlatformGroup[] {
  const groups = new Map<string, SubscriptionPlatformGroup>();
  follows.forEach((item) => {
    if (item.inspirationType === "hotlist") return;
    const platformId = String(item.platformId || "").trim();
    const channelId = item.channelId || item.targetId;
    const category = item.category || "";
    const key = category
      ? `category:${category}`
      : platformId
        ? `platform:${platformId}`
        : `channel:${String(channelId)}`;
    const existing = groups.get(key);
    if (existing) {
      existing.channels.push(item);
      existing.channelCount += 1;
      existing.unreadCount += Number(item.unreadCount || 0);
      if (!category && !existing.platformLogoSourceUrl && item.platformLogoSourceUrl) {
        existing.platformLogoSourceUrl = item.platformLogoSourceUrl;
      }
      return;
    }
    groups.set(key, {
      channelCount: 1,
      channelId: category || platformId ? undefined : channelId,
      channels: [item],
      customSource: !platformId && Boolean(item.customSource),
      category,
      iconSourceUrl: item.iconSourceUrl,
      key,
      name: category || (platformId ? item.platformName || item.name : item.name),
      platformId: !category && platformId ? item.platformId : undefined,
      platformLogoSourceUrl: !category && platformId ? item.platformLogoSourceUrl : undefined,
      sourceScope: item.sourceScope,
      unreadCount: Number(item.unreadCount || 0),
    });
  });
  return [...groups.values()].map((group) => ({
    ...group,
    channels: [...group.channels].sort((left, right) => {
      if (left.pinned !== right.pinned) return left.pinned ? -1 : 1;
      if (left.sortWeight !== right.sortWeight) return left.sortWeight - right.sortWeight;
      return String(left.name).localeCompare(String(right.name), "zh-CN");
    }),
  }));
}

const subscriptionPlatformGroups = computed(() => buildSubscriptionPlatformGroups(visibleSubscriptionFollows.value));
const activeSubscriptionGroupKey = computed(() => {
  if (inspirationRoute.value.view !== "subscription") return "";
  const channelId = String(inspirationRoute.value.channelId || "");
  if (channelId) {
    return (
      subscriptionPlatformGroups.value.find((group) =>
        group.channels.some((channel) => String(channel.channelId || channel.targetId) === channelId)
      )?.key || ""
    );
  }
  const platformId = String(inspirationRoute.value.platformId || "");
  return platformId
    ? subscriptionPlatformGroups.value.find((group) => String(group.platformId || "") === platformId)?.key || ""
    : "";
});

function inspirationTypePath(type: InspirationRouteType) {
  if (type !== "hotlist" && !props.selectionOnly) {
    const firstChannel = buildSubscriptionPlatformGroups(
      followStore.follows.filter((item) => item.followScene === "subscription" && item.inspirationType === type)
    )[0]?.channels[0];
    if (firstChannel) return subscriptionChannelPathForType(firstChannel, type);
  }
  return inspirationMenuPath(type, {
    view: type === "hotlist" ? "hotlist" : "subscription",
  });
}

function hotlistFollowPath(item: InspirationFollow) {
  return item.targetType === "platform"
    ? inspirationMenuPath("hotlist", {
        platformId: item.platformId || item.targetId,
        view: "hotlist",
      })
    : inspirationMenuPath("hotlist", {
        channelId: item.channelId || item.targetId,
        view: "hotlist",
      });
}

function subscriptionFollowPath(item: SubscriptionPlatformGroup) {
  const firstChannel = item.channels[0];
  return firstChannel
    ? subscriptionChannelPath(firstChannel)
    : inspirationMenuPath(inspirationRoute.value.type, { view: "subscription" });
}

function subscriptionChannelPath(item: InspirationFollow) {
  return subscriptionChannelPathForType(item, inspirationRoute.value.type);
}

function subscriptionChannelPathForType(item: InspirationFollow, type: InspirationRouteType) {
  const keepHotlistType = type === "hotlist";
  const subscriptionType: InspirationContentType | undefined =
    item.inspirationType === "hotlist" ? undefined : item.inspirationType;
  return inspirationMenuPath(type, {
    channelId: item.channelId || item.targetId,
    platformId: item.platformId,
    subscriptionType: keepHotlistType ? subscriptionType : undefined,
    view: "subscription",
  });
}

function isHotlistFollowActive(item: InspirationFollow) {
  return (
    inspirationRoute.value.type === "hotlist" &&
    inspirationRoute.value.view === "hotlist" &&
    String(inspirationRoute.value.platformId || "") === String(item.platformId || item.targetId)
  );
}

function isSubscriptionPlatformActive(item: SubscriptionPlatformGroup) {
  const firstChannel = item.channels[0];
  return (
    inspirationRoute.value.view === "subscription" &&
    Boolean(firstChannel) &&
    String(inspirationRoute.value.channelId || "") === String(firstChannel?.channelId || firstChannel?.targetId)
  );
}

function isSubscriptionChannelActive(item: InspirationFollow) {
  return (
    inspirationRoute.value.view === "subscription" &&
    String(inspirationRoute.value.channelId || "") === String(item.channelId || item.targetId)
  );
}

function isSubscriptionGroupExpanded(item: SubscriptionPlatformGroup) {
  return expandedSubscriptionGroups.value.has(item.key);
}

function toggleSubscriptionGroup(item: SubscriptionPlatformGroup) {
  if (item.channelCount <= 1 && !item.category) return;
  const next = new Set(expandedSubscriptionGroups.value);
  if (next.has(item.key)) {
    next.delete(item.key);
  } else {
    next.add(item.key);
  }
  expandedSubscriptionGroups.value = next;
}

function openSubscriptionGroup(item: SubscriptionPlatformGroup) {
  if ((item.channelCount > 1 || item.category) && !expandedSubscriptionGroups.value.has(item.key)) {
    expandedSubscriptionGroups.value = new Set([...expandedSubscriptionGroups.value, item.key]);
  }
  emit("nav-click", subscriptionFollowPath(item));
}

function isActiveSubscription(item: InspirationFollow) {
  return (
    inspirationRoute.value.view === "subscription" &&
    String(inspirationRoute.value.channelId || "") === String(item.channelId || item.targetId)
  );
}

function movedSubscriptionPath(item: InspirationFollow, type: InspirationContentType) {
  const keepHotlistType = inspirationRoute.value.type === "hotlist";
  return inspirationMenuPath(keepHotlistType ? "hotlist" : type, {
    channelId: item.channelId || item.targetId,
    platformId: item.platformId,
    subscriptionType: keepHotlistType ? type : undefined,
    view: "subscription",
  });
}

async function loadMovePreview(item: InspirationFollow) {
  movePreviewLoading.value = true;
  movePreviewError.value = "";
  movePreviewItems.value = [];
  let persistedError = "";
  try {
    const page = await listInspirationSubscriptions({
      channelId: item.channelId || item.targetId,
      limit: 6,
    });
    movePreviewItems.value = Array.isArray(page.items) ? page.items : [];
  } catch (error) {
    persistedError = error instanceof Error ? error.message : "频道预览加载失败";
  }

  if (!movePreviewItems.value.length && item.sourceScope === "system") {
    try {
      movePreviewItems.value = await previewInspirationDiscoveryChannel(item.channelId || item.targetId, 6);
      persistedError = "";
    } catch (error) {
      movePreviewError.value = error instanceof Error ? error.message : "频道预览加载失败";
    }
  } else if (persistedError) {
    movePreviewError.value = persistedError;
  }
  movePreviewLoading.value = false;
}

function openMoveModal(item: InspirationFollow) {
  selectedSubscription.value = item;
  moveType.value = normalizeSubscriptionType(item.inspirationType);
  moveSettings.value = {
    customTitle: item.customTitle || "",
    category: item.category || "",
    isPrivate: Boolean(item.isPrivate),
    hideFromTimeline: Boolean(item.hideFromTimeline),
  };
  moveModalOpen.value = true;
  void loadMovePreview(item);
}

function openCancelConfirm(item: InspirationFollow) {
  selectedSubscription.value = item;
  cancelConfirmOpen.value = true;
}

function subscriptionContextItems(item: InspirationFollow): AppContextMenuOption[] {
  return [
    {
      key: "read-all",
      label: "全部已读",
      icon: CheckCheck,
      disabled: Number(item.unreadCount || 0) <= 0,
    },
    { key: "move", label: "订阅设置", icon: FolderInput },
    { key: "cancel", label: "取消订阅", icon: Trash2, danger: true, separated: true },
  ];
}

function handleSubscriptionContextAction(action: string, item: InspirationFollow) {
  if (subscriptionActionLoading.value) return;
  if (action === "read-all") {
    void markSubscriptionReadAll(item);
    return;
  }
  if (action === "move") {
    openMoveModal(item);
    return;
  }
  if (action === "cancel") {
    openCancelConfirm(item);
  }
}

async function markSubscriptionReadAll(item: InspirationFollow) {
  const channelId = item.channelId || item.targetId;
  if (!channelId || subscriptionActionLoading.value) return;
  subscriptionActionLoading.value = true;
  try {
    await subscriptionStore.markAllRead(channelId);
    message.success("当前频道已全部标记为已读");
  } catch (error) {
    message.error(error instanceof Error ? error.message : "标记全部已读失败");
  } finally {
    subscriptionActionLoading.value = false;
  }
}

async function confirmMoveSubscription() {
  const item = selectedSubscription.value;
  if (!item || subscriptionActionLoading.value) return;
  subscriptionActionLoading.value = true;
  try {
    await followStore.updateSubscription(item.followId, moveType.value, moveSettings.value);
    moveModalOpen.value = false;
    message.success("订阅设置已保存");
    if (isActiveSubscription(item)) {
      emit("nav-click", movedSubscriptionPath(item, moveType.value));
    }
  } catch (error) {
    message.error(error instanceof Error ? error.message : "移动分类失败");
  } finally {
    subscriptionActionLoading.value = false;
  }
}

async function confirmCancelSubscription() {
  const item = selectedSubscription.value;
  if (!item || subscriptionActionLoading.value) return;
  const active = isActiveSubscription(item);
  subscriptionActionLoading.value = true;
  try {
    await followStore.cancelFollow(item.followId);
    cancelConfirmOpen.value = false;
    message.success("已取消订阅");
    if (active) {
      emit("nav-click", inspirationMenuPath(inspirationRoute.value.type, { view: "subscription" }));
    }
  } catch (error) {
    message.error(error instanceof Error ? error.message : "取消订阅失败");
  } finally {
    subscriptionActionLoading.value = false;
  }
}

function unreadLabel(unreadCount: number | null | undefined) {
  const count = Math.max(0, Number(unreadCount || 0));
  return count > 99 ? "99+" : String(count);
}

watch(
  activeSubscriptionGroupKey,
  (groupKey) => {
    if (!groupKey || expandedSubscriptionGroups.value.has(groupKey)) return;
    const group = subscriptionPlatformGroups.value.find((item) => item.key === groupKey);
    if (!group || (group.channelCount <= 1 && !group.category)) return;
    expandedSubscriptionGroups.value = new Set([...expandedSubscriptionGroups.value, groupKey]);
  },
  { immediate: true }
);

watch(
  [() => props.selectionOnly || route.path.startsWith("/ideas"), () => props.workspaceId] as const,
  ([active, workspaceId]) => {
    if (active) {
      inspirationStore.activateWorkspace(workspaceId);
      void followStore.loadFollows().catch(() => undefined);
    }
  },
  { immediate: true }
);
</script>

<template>
  <div class="studio-inspiration-menu-panel">
    <section class="studio-inspiration-menu-section" aria-label="灵感类型">
      <div class="studio-menu-area-label">灵感类型</div>
      <AppMenu class="studio-inspiration-type-list">
        <AppTooltip v-for="item in inspirationTypeItems" :key="item.key" :title="item.label" placement="bottom">
          <AppMenuItem
            class="studio-inspiration-type-item"
            :class="{ active: inspirationRoute.type === item.key }"
            :aria-label="item.label"
            :aria-current="inspirationRoute.type === item.key ? 'page' : undefined"
            @click="emit('nav-click', inspirationTypePath(item.key))"
          >
            <component :is="item.icon" aria-hidden="true" />
          </AppMenuItem>
        </AppTooltip>
      </AppMenu>
    </section>

    <section class="studio-inspiration-menu-section" aria-label="收藏">
      <div class="studio-inspiration-menu-section-head">
        <span>收藏</span>
        <small>{{ hotlistFollows.length }}</small>
      </div>
      <AppMenu v-if="hotlistFollows.length" class="studio-inspiration-follow-list">
        <AppMenuItem
          v-for="item in hotlistFollows"
          :key="item.followId"
          class="studio-inspiration-follow-item"
          :class="{ active: isHotlistFollowActive(item) }"
          @click="emit('nav-click', hotlistFollowPath(item))"
        >
          <PlatformAvatar :name="item.name" :src="item.iconSourceUrl" size="small" />
          <span class="studio-inspiration-follow-copy">
            <strong>{{ item.name }}</strong>
            <small>热榜平台</small>
          </span>
        </AppMenuItem>
      </AppMenu>
      <p v-else class="studio-inspiration-menu-empty">收藏的热榜平台会显示在这里。</p>
    </section>

    <section class="studio-inspiration-menu-section studio-inspiration-subscription-section" aria-label="订阅">
      <div class="studio-inspiration-menu-section-head">
        <span>订阅</span>
        <small v-if="totalSubscriptionUnread">{{ totalSubscriptionUnread }} 未读</small>
        <small v-else>{{ subscriptionPlatformGroups.length }}</small>
      </div>
      <AppMenuItem v-if="selectionOnly" class="studio-inspiration-follow-item"
        :active="inspirationRoute.view === 'subscription' && !inspirationRoute.channelId && !inspirationRoute.platformId"
        @click="emit('nav-click', inspirationMenuPath(inspirationRoute.type, { view: 'subscription' }))">全部订阅</AppMenuItem>
      <AppMenu v-if="subscriptionPlatformGroups.length" class="studio-inspiration-follow-list">
        <div v-for="item in subscriptionPlatformGroups" :key="item.key" class="studio-inspiration-subscription-group">
          <div
            v-if="item.category || (item.platformId && item.channelCount > 1)"
            class="studio-inspiration-subscription-platform"
            :class="{ active: isSubscriptionPlatformActive(item) }"
          >
            <button
              type="button"
              class="studio-inspiration-subscription-toggle"
              :class="{ expanded: isSubscriptionGroupExpanded(item) }"
              :aria-label="`${isSubscriptionGroupExpanded(item) ? '收起' : '展开'}${item.name}订阅频道`"
              :aria-expanded="isSubscriptionGroupExpanded(item)"
              @click="toggleSubscriptionGroup(item)"
            >
              <ChevronRight aria-hidden="true" />
            </button>
            <AppMenuItem
              class="studio-inspiration-follow-item studio-inspiration-platform-item"
              :active="isSubscriptionPlatformActive(item)"
              @click="openSubscriptionGroup(item)"
            >
              <Folder v-if="item.category" class="size-6 shrink-0" aria-hidden="true" />
              <PlatformAvatar v-else :name="item.name" :src="item.platformLogoSourceUrl" size="small" />
              <span class="studio-inspiration-follow-copy">
                <strong>{{ item.name }}</strong>
                <small>{{ item.channelCount }} 个订阅频道</small>
              </span>
              <span v-if="item.unreadCount" class="studio-inspiration-unread">{{ unreadLabel(item.unreadCount) }}</span>
            </AppMenuItem>
          </div>

          <component
            :is="selectionOnly ? 'div' : AppContextMenu"
            v-else
            v-bind="selectionOnly ? {} : { items: subscriptionContextItems(item.channels[0]!) }"
            @select="handleSubscriptionContextAction($event, item.channels[0]!)"
          >
            <AppMenuItem
              class="studio-inspiration-follow-item"
              :active="isSubscriptionChannelActive(item.channels[0]!)"
              @click="emit('nav-click', subscriptionChannelPath(item.channels[0]!))"
            >
              <SocialAccountAvatar
                channel-icon
                :name="item.channels[0]?.name || item.name"
                :source="item.channels[0]?.sourceUrl"
                :original="item.channels[0]?.iconSourceUrl"
                :platform="item.platformLogoSourceUrl || item.channels[0]?.platformLogoSourceUrl"
                size="small"
              />
              <span class="studio-inspiration-follow-copy">
                <strong>{{ item.channels[0]?.name || item.name }}</strong>
                <small>
                  {{ item.category || (item.platformId ? item.name : item.customSource ? "自定义 RSS" : "RSS 频道") }}
                </small>
              </span>
              <span v-if="item.unreadCount" class="studio-inspiration-unread">{{ unreadLabel(item.unreadCount) }}</span>
            </AppMenuItem>
          </component>

          <div
            v-if="(item.category || (item.platformId && item.channelCount > 1)) && isSubscriptionGroupExpanded(item)"
            class="studio-inspiration-channel-list"
            role="group"
            :aria-label="`${item.name}订阅频道`"
          >
            <component
              :is="selectionOnly ? 'div' : AppContextMenu"
              v-for="channel in item.channels"
              :key="channel.followId"
              v-bind="selectionOnly ? {} : { items: subscriptionContextItems(channel) }"
              @select="handleSubscriptionContextAction($event, channel)"
            >
              <AppMenuItem
                class="studio-inspiration-follow-item studio-inspiration-channel-item"
                :active="isSubscriptionChannelActive(channel)"
                @click="emit('nav-click', subscriptionChannelPath(channel))"
              >
                <SocialAccountAvatar
                  channel-icon
                  :name="channel.name"
                  :source="channel.sourceUrl"
                  :platform="channel.platformLogoSourceUrl || item.platformLogoSourceUrl"
                  :original="channel.iconSourceUrl"
                  size="small"
                />
                <span class="studio-inspiration-follow-copy">
                  <strong>{{ channel.name }}</strong>
                </span>
                <span v-if="channel.unreadCount" class="studio-inspiration-unread">{{
                  unreadLabel(channel.unreadCount)
                }}</span>
              </AppMenuItem>
            </component>
          </div>
        </div>
      </AppMenu>
      <p v-else class="studio-inspiration-menu-empty">当前类型还没有订阅频道。</p>
    </section>

    <AppButton
      v-if="!selectionOnly"
      class="studio-inspiration-add"
      type="primary"
      @click="emit('nav-click', `/ideas/discover?type=${encodeURIComponent(inspirationRoute.type)}&mode=popular`)"
    >
      <CirclePlus aria-hidden="true" />
      新增订阅
    </AppButton>

    <SubscriptionTypePreviewModal
      :open="moveModalOpen"
      title="订阅设置"
      ok-text="保存"
      :confirm-loading="subscriptionActionLoading"
      :channel-name="selectedSubscription?.name"
      :platform-name="selectedSubscription?.platformName"
      :icon-source-url="selectedSubscription?.iconSourceUrl"
      :channel-meta="`${selectedSubscription?.platformName || 'RSS 频道'} · 已订阅`"
      :recommended-type="normalizeSubscriptionType(selectedSubscription?.inspirationType)"
      recommendation-label="当前"
      recommendation-reason="移动后，频道会出现在所选灵感类型下，并使用对应内容布局。"
      :selected-type="moveType"
      :preview-items="movePreviewItems"
      :preview-loading="movePreviewLoading"
      :preview-error="movePreviewError"
      empty-text="当前频道暂无可预览内容，移动分类不会影响后续采集。"
      @confirm="confirmMoveSubscription"
      @update:selected-type="moveType = $event"
      @update:open="moveModalOpen = $event"
    >
      <template #settings>
        <SubscriptionSettingsFields
          v-model="moveSettings"
          :categories="categories"
          :suggested-name="selectedSubscription?.name"
        />
      </template>
    </SubscriptionTypePreviewModal>

    <AppConfirmModal
      v-model:open="cancelConfirmOpen"
      title="取消订阅吗？"
      description="取消后，该频道不会继续出现在你的订阅列表中；频道目录和已有公共内容不会被删除。"
      target-label="订阅频道"
      :target="selectedSubscription?.name || ''"
      ok-text="取消订阅"
      :confirm-loading="subscriptionActionLoading"
      @confirm="confirmCancelSubscription"
    />
  </div>
</template>
