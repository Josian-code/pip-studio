<script setup lang="ts">
import { onBeforeUnmount, onBeforeUpdate, onMounted, onUpdated, ref } from "vue";
import { ExternalLink, Sparkles } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";
import type { InspirationSubscriptionItem } from "../../api";
import {
  formatInspirationFeedTime,
  inspirationPlayableMediaUrl,
} from "../../model/feed-presentation";
import { useDelayedSubscriptionRead } from "../../model/useDelayedSubscriptionRead";
import { useActiveMediaController } from "../../model/useActiveMediaController";
import HotspotCover from "../../hotspot/ui/HotspotCover.vue";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

defineProps<{ items: InspirationSubscriptionItem[] }>();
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

function coverUrl(item: InspirationSubscriptionItem) {
  return item.coverSourceUrl || "";
}

const audioElements = ref<HTMLAudioElement[]>([]);
const { activateAudio, releaseAudio } = useActiveMediaController();
let renderedAudioElements = new Set<HTMLAudioElement>();

function onAudioPlay(event: Event) {
  const element = event.currentTarget instanceof HTMLAudioElement ? event.currentTarget : null;
  if (element) activateAudio(element);
}

onBeforeUpdate(() => {
  audioElements.value = [];
});

function syncRenderedAudioElements() {
  const current = new Set(audioElements.value);
  renderedAudioElements.forEach((element) => {
    if (!current.has(element)) {
      element.pause();
      releaseAudio(element);
    }
  });
  renderedAudioElements = current;
}

onMounted(syncRenderedAudioElements);
onUpdated(syncRenderedAudioElements);

onBeforeUnmount(() => {
  renderedAudioElements.forEach((element) => {
    element.pause();
    releaseAudio(element);
  });
  renderedAudioElements.clear();
});
</script>

<template>
  <BoundedVirtualFeed
    preserve-anchor
    @window-change="emit('windowChange', $event)"
    :items="items"
    class-name="inspiration-audio-list"
    :estimate-size="104"
    :gap="10"
    :item-key="(item) => item.itemId"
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
      <div class="inspiration-audio-cover">
        <HotspotCover
          class="inspiration-subscription-cover"
          :cover-url="coverUrl(item)"
          :platform-logo-url="item.platformLogoSourceUrl"
          :platform-name="item.platformName || item.channelName"
          :title="item.title"
        />
        <i v-if="item.unread" aria-label="未读"></i>
      </div>
      <div class="inspiration-audio-copy">
        <span>{{ item.channelName }}</span>
        <h2>{{ item.title }}</h2>
        <p>{{ item.summary || item.author || "暂无节目简介" }}</p>
        <time>{{ formatInspirationFeedTime(item.publishedTime || item.feedTime) }}</time>
      </div>
      <audio
        v-if="inspirationPlayableMediaUrl(item, 'audio')"
        ref="audioElements"
        :src="inspirationPlayableMediaUrl(item, 'audio')"
        controls
        preload="none"
        @click.stop
        @play="onAudioPlay"
      ></audio>
      <div class="inspiration-audio-actions" @click.stop>
        <AppButton type="text" size="small" @click="emit('original', item)">
          <ExternalLink aria-hidden="true" />查看原文
        </AppButton>
        <AppButton type="text" size="small" @click="emit('create', item)">
          <Sparkles aria-hidden="true" />去创作
        </AppButton>
      </div>
    </article>
    </template>
  </BoundedVirtualFeed>
</template>
