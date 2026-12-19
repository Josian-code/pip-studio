<script setup lang="ts">

import MediaCardActions from "./MediaCardActions.vue";
import type { InspirationImageMediaItem } from "../../api";
import HotspotCover from "../../hotspot/ui/HotspotCover.vue";
import { formatInspirationFeedTime } from "../../model/feed-presentation";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

defineProps<{ items: InspirationImageMediaItem[] }>();
const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationImageMediaItem];
  open: [item: InspirationImageMediaItem];
  original: [item: InspirationImageMediaItem];
}>();

function openItem(item: InspirationImageMediaItem) {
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
      @click="openItem(item)"
      @keydown.enter.self.prevent="openItem(item)"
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
        <MediaCardActions @original="emit('original', item)" @create="emit('create', item)" />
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
