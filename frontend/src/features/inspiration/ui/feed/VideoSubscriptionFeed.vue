<script setup lang="ts">
import { ref } from "vue";

import MediaCardActions from "./MediaCardActions.vue";
import type { InspirationSubscriptionItem } from "../../api";
import { formatInspirationFeedTime } from "../../model/feed-presentation";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";
import SubscriptionVideoPoster from "./SubscriptionVideoPoster.vue";

defineProps<{ items: InspirationSubscriptionItem[] }>();
const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationSubscriptionItem];
  open: [item: InspirationSubscriptionItem];
  original: [item: InspirationSubscriptionItem];
}>();

const hovered = ref("");

function enterItem(item: InspirationSubscriptionItem) {
  hovered.value = String(item.itemId);
}

function leaveItem() {
  hovered.value = "";
}

function openItem(item: InspirationSubscriptionItem) {
  emit("open", item);
}
</script>

<template>
  <BoundedVirtualFeed
    preserve-anchor
    :items="items"
    class-name="inspiration-video-grid"
    :estimate-size="210"
    :gap="14"
    :item-key="(item) => item.itemId"
    :max-lanes="4"
    :media-aspect-ratio="16 / 9"
    :overscan="8"
    @window-change="emit('windowChange', $event)"
  >
    <template #default="{ item }">
    <article
      :class="{ unread: item.unread }"
      role="button"
      tabindex="0"
      @mouseenter="enterItem(item)"
      @mouseleave="leaveItem"
      @click="openItem(item)"
      @keydown.enter.self.prevent="openItem(item)"
    >
      <SubscriptionVideoPoster :item="item" :hovered="hovered === String(item.itemId)">
        <i v-if="item.unread" aria-label="未读"></i>
        <MediaCardActions @original="emit('original', item)" @create="emit('create', item)" />
      </SubscriptionVideoPoster>
      <h2>{{ item.title }}</h2>
      <p>{{ item.channelName }} · {{ formatInspirationFeedTime(item.publishedTime || item.feedTime) }}</p>
    </article>
    </template>
  </BoundedVirtualFeed>
</template>
