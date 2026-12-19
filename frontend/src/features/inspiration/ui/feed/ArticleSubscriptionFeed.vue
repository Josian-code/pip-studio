<script setup lang="ts">
import { ExternalLink, Sparkles } from "lucide-vue-next";

import { PlatformAvatar } from "@/entities/platform";
import { AppButton } from "@/shared/ui";
import type { InspirationSubscriptionItem } from "../../api";
import {
  formatInspirationFeedTime,
  inspirationIndustryLabels,
  inspirationPlayableMediaUrl,
} from "../../model/feed-presentation";
import HotspotCover from "../../hotspot/ui/HotspotCover.vue";
import SubscriptionAudio from "./SubscriptionAudio.vue";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

defineProps<{
  items: InspirationSubscriptionItem[];
  audio?: boolean;
}>();

const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationSubscriptionItem];
  open: [item: InspirationSubscriptionItem];
  original: [item: InspirationSubscriptionItem];
}>();

function cardSummary(item: InspirationSubscriptionItem) {
  const summary = item.summary?.trim();
  if (!summary || /^unknown?$/i.test(summary)) return "";
  return summary.replace(/\s+/g, " ") === item.title.trim().replace(/\s+/g, " ") ? "" : summary;
}

function openItem(item: InspirationSubscriptionItem) {
  emit("open", item);
}

function sourceUrl(item: InspirationSubscriptionItem) {
  return String(item.sourceUrl || item.canonicalUrl || "").trim();
}

function publishedLabel(item: InspirationSubscriptionItem) {
  return formatInspirationFeedTime(item.publishedTime || item.feedTime);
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
      @click="openItem(item)"
      @keydown.enter.self.prevent="openItem(item)"
      @keydown.space.self.prevent="openItem(item)"
    >
      <HotspotCover
        class="inspiration-news-cover"
        :cover-url="item.coverSourceUrl"
        :platform-logo-url="item.platformLogoSourceUrl"
        :platform-name="item.platformName || item.channelName"
        :title="item.title"
      />

      <div class="inspiration-news-main" :class="{ 'is-audio': audio }">
        <i v-if="item.unread" class="inspiration-unread-dot" aria-label="未读"></i>
        <div class="inspiration-news-copy">
          <h2>{{ item.title }}</h2>
          <p v-if="cardSummary(item)">{{ cardSummary(item) }}</p>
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
          <div class="is-time"><dt>{{ item.publishedTimeReliable === false ? "收录时间" : "发布时间" }}</dt><dd>{{ publishedLabel(item) }}</dd></div>
        </dl>

        <SubscriptionAudio
          v-if="audio && inspirationPlayableMediaUrl(item, 'audio')"
          :src="inspirationPlayableMediaUrl(item, 'audio')"
          :title="item.title"
        />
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
