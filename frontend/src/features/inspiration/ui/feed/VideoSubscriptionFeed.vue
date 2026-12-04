<script setup lang="ts">
import { ref } from "vue";
import { ExternalLink, Sparkles } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";
import type { InspirationSubscriptionItem } from "../../api";
import { formatInspirationFeedTime } from "../../model/feed-presentation";
import { useDelayedSubscriptionRead } from "../../model/useDelayedSubscriptionRead";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";
import SubscriptionVideoPoster from "./SubscriptionVideoPoster.vue";

defineProps<{ items: InspirationSubscriptionItem[] }>();
const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationSubscriptionItem];
  read: [item: InspirationSubscriptionItem];
  open: [item: InspirationSubscriptionItem];
  original: [item: InspirationSubscriptionItem];
}>();

const hovered = ref("");
const { cancelRead, scheduleRead } = useDelayedSubscriptionRead<InspirationSubscriptionItem>((item) => emit("read", item));

function enterItem(item: InspirationSubscriptionItem) {
  hovered.value = String(item.itemId);
  scheduleRead(item);
}

function leaveItem() {
  hovered.value = "";
  cancelRead();
}

function openItem(item: InspirationSubscriptionItem) {
  cancelRead();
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
        <div class="inspiration-media-card-actions" @click.stop>
          <AppButton type="text" size="small" aria-label="查看原文" title="查看原文" @click="emit('original', item)">
            <ExternalLink aria-hidden="true" />
          </AppButton>
          <AppButton type="text" size="small" aria-label="去创作" title="去创作" @click="emit('create', item)">
            <Sparkles aria-hidden="true" />
          </AppButton>
        </div>
      </SubscriptionVideoPoster>
      <h2>{{ item.title }}</h2>
      <p>{{ item.channelName }} · {{ formatInspirationFeedTime(item.publishedTime || item.feedTime) }}</p>
    </article>
    </template>
  </BoundedVirtualFeed>
</template>
