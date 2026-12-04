<script setup lang="ts">
import { Clock3, ExternalLink, Flame, Rss, Sparkles } from "lucide-vue-next";

import { PlatformAvatar } from "@/entities/platform";
import { AppButton } from "@/shared/ui";
import type { InspirationSubscriptionItem } from "../../api";
import {
  formatInspirationFeedTime,
  inspirationIndustryLabels,
  inspirationMetricDisplays,
} from "../../model/feed-presentation";
import { useDelayedSubscriptionRead } from "../../model/useDelayedSubscriptionRead";
import HotspotCover from "../../hotspot/ui/HotspotCover.vue";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

defineProps<{
  items: InspirationSubscriptionItem[];
}>();

const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationSubscriptionItem];
  read: [item: InspirationSubscriptionItem];
  open: [item: InspirationSubscriptionItem];
  original: [item: InspirationSubscriptionItem];
}>();
const { cancelRead, scheduleRead } = useDelayedSubscriptionRead<InspirationSubscriptionItem>((item) => emit("read", item));

function openItem(item: InspirationSubscriptionItem) {
  cancelRead();
  emit("open", item);
}

function sourceUrl(item: InspirationSubscriptionItem) {
  return String(item.sourceUrl || item.canonicalUrl || "").trim();
}

function publishedLabel(item: InspirationSubscriptionItem) {
  return formatInspirationFeedTime(item.publishedTime || item.feedTime);
}

function updatedLabel(item: InspirationSubscriptionItem) {
  return formatInspirationFeedTime(item.lastSeenTime || item.feedTime);
}

function industryLabel(item: InspirationSubscriptionItem) {
  return inspirationIndustryLabels(item).join("、") || "未分类";
}
</script>

<template>
  <BoundedVirtualFeed
    preserve-anchor
    @window-change="emit('windowChange', $event)"
    :items="items"
    class-name="inspiration-news-list"
    :estimate-size="162"
    :gap="10"
    :item-key="(item) => item.itemId"
  >
    <template #default="{ item }">
    <article
      class="inspiration-news-row studio-card-base studio-card-base--interactive"
      :class="{ unread: item.unread }"
      role="button"
      tabindex="0"
      @mouseenter="scheduleRead(item)"
      @mouseleave="cancelRead"
      @click="openItem(item)"
      @keydown.enter.prevent="openItem(item)"
      @keydown.space.prevent="openItem(item)"
    >
      <HotspotCover
        class="inspiration-news-cover"
        :cover-url="item.coverSourceUrl"
        :platform-logo-url="item.platformLogoSourceUrl"
        :platform-name="item.platformName || item.channelName"
        :title="item.title"
      />

      <div class="inspiration-news-main">
        <i v-if="item.unread" class="inspiration-unread-dot" aria-label="未读"></i>
        <div class="inspiration-news-copy">
          <h2>{{ item.title }}</h2>
          <p>{{ item.summary || "暂无摘要" }}</p>
        </div>

        <div class="inspiration-news-signal" aria-label="RSS 频道与发布时间">
          <div>
            <Rss aria-hidden="true" />
            <span>RSS 频道</span>
            <strong>{{ item.channelName }}</strong>
          </div>
          <div>
            <Clock3 aria-hidden="true" />
            <span>{{ item.publishedTimeReliable === false ? "收录时间" : "发布时间" }}</span>
            <strong>{{ publishedLabel(item) }}</strong>
          </div>
        </div>

        <dl class="inspiration-card-facts">
          <div class="is-platform">
            <dt>平台</dt>
            <dd class="inspiration-platform-fact">
              <PlatformAvatar
                :name="item.platformName || item.channelName"
                :src="item.platformLogoSourceUrl"
                size="tiny"
              />
              <span>{{ item.platformName || item.channelName }}</span>
            </dd>
          </div>
          <div class="is-channel"><dt>频道</dt><dd>{{ item.channelName }}</dd></div>
          <div class="is-industry"><dt>行业</dt><dd>{{ industryLabel(item) }}</dd></div>
          <div class="is-time"><dt>发布时间</dt><dd>{{ publishedLabel(item) }}</dd></div>
          <div class="is-updated"><dt>更新时间</dt><dd>{{ updatedLabel(item) }}</dd></div>
        </dl>

        <div class="inspiration-raw-metrics">
          <span class="inspiration-raw-metrics-label"><Flame aria-hidden="true" />原始热度</span>
          <span
            v-for="metric in inspirationMetricDisplays(item)"
            :key="`${item.itemId}-${metric.key}`"
            class="inspiration-raw-metric"
          >
            <strong v-if="metric.label !== '热度'">{{ metric.label }}</strong>
            {{ metric.value }}
          </span>
          <span v-if="!inspirationMetricDisplays(item).length" class="inspiration-raw-metric is-empty">
            暂无原始指标
          </span>
        </div>
      </div>

      <div class="inspiration-row-actions" @click.stop @keydown.stop>
        <AppButton :disabled="!sourceUrl(item)" @click="emit('original', item)">
          <template #icon><ExternalLink aria-hidden="true" /></template>
          查看原文
        </AppButton>
        <AppButton type="primary" @click="emit('create', item)">
          <template #icon><Sparkles aria-hidden="true" /></template>
          去创作
        </AppButton>
      </div>
    </article>
    </template>
  </BoundedVirtualFeed>
</template>
