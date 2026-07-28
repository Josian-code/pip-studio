<script setup lang="ts">
import { computed, ref, watch } from "vue";
import { useRoute } from "vue-router";
import {
  BookOpenText,
  ChevronRight,
  CirclePlus,
  Headphones,
  Image,
  Newspaper,
  Radio,
  Video,
} from "lucide-vue-next";

import { AppButton, AppMenu, AppMenuItem, AppTooltip } from "@/shared/ui";
import { PlatformAvatar } from "@/entities/platform";
import {
  inspirationMenuPath,
  normalizeInspirationRoute,
} from "../model/route-state";
import { useInspirationStore } from "../model/inspiration.store";
import type {
  InspirationContentType,
  InspirationFollow,
  InspirationRouteType,
  InspirationTargetId,
} from "../api";

interface SubscriptionPlatformGroup {
  channelCount: number;
  channelId?: InspirationTargetId | undefined;
  channels: InspirationFollow[];
  customSource: boolean;
  iconSourceUrl?: string | undefined;
  key: string;
  name: string;
  platformId?: InspirationTargetId | undefined;
  sourceScope?: string | undefined;
  unreadCount: number;
}

const props = defineProps<{
  workspaceId?: InspirationTargetId | null | undefined;
}>();

const emit = defineEmits<{
  "nav-click": [path: string];
}>();

const route = useRoute();
const inspirationStore = useInspirationStore();
const expandedSubscriptionGroups = ref<Set<string>>(new Set());
const inspirationRoute = computed(() => normalizeInspirationRoute(route.query, route.path));

const inspirationTypeItems = [
  { key: "hotlist", label: "全部热榜", icon: Newspaper },
  { key: "article", label: "文章", icon: BookOpenText },
  { key: "social", label: "社交媒体", icon: Radio },
  { key: "image", label: "图片", icon: Image },
  { key: "audio", label: "音乐", icon: Headphones },
  { key: "video", label: "视频", icon: Video },
] satisfies Array<{ key: InspirationRouteType; label: string; icon: unknown }>;

const hotlistFollows = computed(() =>
  inspirationStore.follows.filter(
    (item) => item.followScene === "hotlist" && item.targetType === "platform"
  )
);
const visibleSubscriptionFollows = computed(() => {
  const type = inspirationRoute.value.type;
  return inspirationStore.follows.filter(
    (item) =>
      item.followScene === "subscription" &&
      (type === "hotlist" || item.inspirationType === type)
  );
});
const totalSubscriptionUnread = computed(() =>
  visibleSubscriptionFollows.value.reduce((total, item) => total + Number(item.unreadCount || 0), 0)
);
const subscriptionPlatformGroups = computed<SubscriptionPlatformGroup[]>(() => {
  const groups = new Map<string, SubscriptionPlatformGroup>();
  visibleSubscriptionFollows.value.forEach((item) => {
    if (item.inspirationType === "hotlist") return;
    const platformId = String(item.platformId || "").trim();
    const channelId = item.channelId || item.targetId;
    const key = platformId
      ? `platform:${platformId}`
      : `channel:${String(channelId)}`;
    const existing = groups.get(key);
    if (existing) {
      existing.channels.push(item);
      existing.channelCount += 1;
      existing.unreadCount += Number(item.unreadCount || 0);
      if (!existing.iconSourceUrl && item.iconSourceUrl) {
        existing.iconSourceUrl = item.iconSourceUrl;
      }
      return;
    }
    groups.set(key, {
      channelCount: 1,
      channelId: platformId ? undefined : channelId,
      channels: [item],
      customSource: !platformId && Boolean(item.customSource),
      iconSourceUrl: item.iconSourceUrl,
      key,
      name: platformId ? item.platformName || item.name : item.name,
      platformId: platformId ? item.platformId : undefined,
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
});
const activeSubscriptionGroupKey = computed(() => {
  if (inspirationRoute.value.view !== "subscription") return "";
  const channelId = String(inspirationRoute.value.channelId || "");
  if (channelId) {
    return subscriptionPlatformGroups.value.find((group) =>
      group.channels.some(
        (channel) => String(channel.channelId || channel.targetId) === channelId
      )
    )?.key || "";
  }
  const platformId = String(inspirationRoute.value.platformId || "");
  return platformId
    ? subscriptionPlatformGroups.value.find(
        (group) => String(group.platformId || "") === platformId
      )?.key || ""
    : "";
});

function inspirationTypePath(type: InspirationRouteType) {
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
  const keepHotlistType = inspirationRoute.value.type === "hotlist";
  const subscriptionType: InspirationContentType | undefined =
    item.inspirationType === "hotlist" ? undefined : item.inspirationType;
  return inspirationMenuPath(inspirationRoute.value.type, {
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
    String(inspirationRoute.value.channelId || "") ===
      String(firstChannel?.channelId || firstChannel?.targetId)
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
  if (item.channelCount <= 1) return;
  const next = new Set(expandedSubscriptionGroups.value);
  if (next.has(item.key)) {
    next.delete(item.key);
  } else {
    next.add(item.key);
  }
  expandedSubscriptionGroups.value = next;
}

function openSubscriptionGroup(item: SubscriptionPlatformGroup) {
  if (item.channelCount > 1 && !expandedSubscriptionGroups.value.has(item.key)) {
    expandedSubscriptionGroups.value = new Set([
      ...expandedSubscriptionGroups.value,
      item.key,
    ]);
  }
  emit("nav-click", subscriptionFollowPath(item));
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
    if (!group || group.channelCount <= 1) return;
    expandedSubscriptionGroups.value = new Set([
      ...expandedSubscriptionGroups.value,
      groupKey,
    ]);
  },
  { immediate: true }
);

watch(
  [() => route.path.startsWith("/ideas"), () => props.workspaceId] as const,
  ([active, workspaceId]) => {
    if (active) {
      inspirationStore.activateWorkspace(workspaceId);
      void inspirationStore.loadFollows().catch(() => undefined);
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
        <AppTooltip
          v-for="item in inspirationTypeItems"
          :key="item.key"
          :title="item.label"
          placement="bottom"
        >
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
      <AppMenu v-if="subscriptionPlatformGroups.length" class="studio-inspiration-follow-list">
        <div
          v-for="item in subscriptionPlatformGroups"
          :key="item.key"
          class="studio-inspiration-subscription-group"
        >
          <div
            v-if="item.platformId && item.channelCount > 1"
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
              <PlatformAvatar :name="item.name" :src="item.iconSourceUrl" size="small" />
              <span class="studio-inspiration-follow-copy">
                <strong>{{ item.name }}</strong>
                <small>{{ item.channelCount }} 个订阅频道</small>
              </span>
              <span v-if="item.unreadCount" class="studio-inspiration-unread">{{ unreadLabel(item.unreadCount) }}</span>
            </AppMenuItem>
          </div>

          <AppMenuItem
            v-else
            class="studio-inspiration-follow-item"
            :active="isSubscriptionChannelActive(item.channels[0]!)"
            @click="emit('nav-click', subscriptionChannelPath(item.channels[0]!))"
          >
            <PlatformAvatar
              :name="item.channels[0]?.name || item.name"
              :src="item.channels[0]?.iconSourceUrl || item.iconSourceUrl"
              size="small"
            />
            <span class="studio-inspiration-follow-copy">
              <strong>{{ item.channels[0]?.name || item.name }}</strong>
              <small>
                {{ item.platformId ? item.name : item.customSource ? "自定义 RSS" : "RSS 频道" }}
              </small>
            </span>
            <span v-if="item.unreadCount" class="studio-inspiration-unread">{{ unreadLabel(item.unreadCount) }}</span>
          </AppMenuItem>

          <div
            v-if="item.platformId && item.channelCount > 1 && isSubscriptionGroupExpanded(item)"
            class="studio-inspiration-channel-list"
            role="group"
            :aria-label="`${item.name}订阅频道`"
          >
            <AppMenuItem
              v-for="channel in item.channels"
              :key="channel.followId"
              class="studio-inspiration-follow-item studio-inspiration-channel-item"
              :active="isSubscriptionChannelActive(channel)"
              @click="emit('nav-click', subscriptionChannelPath(channel))"
            >
              <PlatformAvatar
                :name="channel.name"
                :src="channel.iconSourceUrl || item.iconSourceUrl"
                size="small"
              />
              <span class="studio-inspiration-follow-copy">
                <strong>{{ channel.name }}</strong>
              </span>
              <span v-if="channel.unreadCount" class="studio-inspiration-unread">{{ unreadLabel(channel.unreadCount) }}</span>
            </AppMenuItem>
          </div>
        </div>
      </AppMenu>
      <p v-else class="studio-inspiration-menu-empty">当前类型还没有订阅频道。</p>
    </section>

    <AppButton
      class="studio-inspiration-add"
      type="primary"
      @click="
        emit(
          'nav-click',
          `/ideas/discover?type=${encodeURIComponent(inspirationRoute.type)}&mode=popular`
        )
      "
    >
      <CirclePlus aria-hidden="true" />
      新增订阅
    </AppButton>
  </div>
</template>
