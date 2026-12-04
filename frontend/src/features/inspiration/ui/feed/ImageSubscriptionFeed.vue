<script setup lang="ts">
import { ExternalLink, Sparkles } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";
import type { InspirationImageMediaItem } from "../../api";
import { useDelayedSubscriptionRead } from "../../model/useDelayedSubscriptionRead";
import HotspotCover from "../../hotspot/ui/HotspotCover.vue";
import { formatInspirationFeedTime } from "../../model/feed-presentation";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

defineProps<{ items: InspirationImageMediaItem[] }>();
const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationImageMediaItem];
  read: [item: InspirationImageMediaItem];
  open: [item: InspirationImageMediaItem];
  original: [item: InspirationImageMediaItem];
}>();
const { cancelRead, scheduleRead } = useDelayedSubscriptionRead<InspirationImageMediaItem>((item) => emit("read", item));

function openItem(item: InspirationImageMediaItem) {
  cancelRead();
  emit("open", item);
}

function imageUrl(item: InspirationImageMediaItem) {
  return item.media.sourceUrl || item.media.posterUrl || "";
}
</script>

<template>
  <BoundedVirtualFeed
    preserve-anchor
    @window-change="emit('windowChange', $event)"
    :items="items"
    class-name="inspiration-image-grid"
    :estimate-size="240"
    :gap="14"
    :item-key="(item) => `${item.itemId}:${item.media.mediaKey}`"
    :max-lanes="4"
    :media-aspect-ratio="4 / 3"
    :overscan="8"
  >
    <template #default="{ item }">
    <article
      :class="{ unread: item.unread }"
      role="button"
      tabindex="0"
      @mouseenter="scheduleRead(item)"
      @mouseleave="cancelRead"
      @click="openItem(item)"
      @keydown.enter.prevent="openItem(item)"
    >
      <div class="inspiration-image-media">
        <HotspotCover
          class="inspiration-subscription-cover"
          :cover-url="imageUrl(item)"
          :platform-logo-url="item.platformLogoSourceUrl"
          :platform-name="item.platformName || item.channelName"
          :title="item.media.title || item.title"
        />
        <i v-if="item.unread" aria-label="未读"></i>
        <div class="inspiration-media-card-actions" @click.stop>
          <AppButton type="text" size="small" aria-label="查看原文" title="查看原文" @click="emit('original', item)">
            <ExternalLink aria-hidden="true" />
          </AppButton>
          <AppButton type="text" size="small" aria-label="去创作" title="去创作" @click="emit('create', item)">
            <Sparkles aria-hidden="true" />
          </AppButton>
        </div>
      </div>
      <h2>{{ item.title }}</h2>
      <p>
        {{ item.channelName }} · {{ formatInspirationFeedTime(item.publishedTime || item.feedTime) }}
        <span v-if="item.sameItemMediaCount > 1"> · {{ item.mediaPosition }}/{{ item.sameItemMediaCount }}</span>
      </p>
    </article>
    </template>
  </BoundedVirtualFeed>
</template>
