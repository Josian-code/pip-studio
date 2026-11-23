<script setup lang="ts">
import { ref } from "vue";
import { ExternalLink, Sparkles } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";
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
      @mouseenter="hovered = String(item.itemId)"
      @mouseleave="hovered = ''"
      @click="emit('open', item)"
      @keydown.enter.prevent="emit('open', item)"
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
