<script setup lang="ts">
import { onBeforeUnmount, ref } from "vue";
import { ExternalLink, Play, Sparkles, Video } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";
import type { InspirationSubscriptionItem } from "../../api";
import {
  formatInspirationFeedTime,
  inspirationMediaPosterUrl,
  inspirationMediaUrl,
} from "../../model/feed-presentation";
import { useActiveMediaController } from "../../model/useActiveMediaController";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";

/** 桌面端悬浮预览延迟，避免鼠标掠过卡片时创建第三方播放器。 */
const VIDEO_PREVIEW_DELAY_MS = 180;

defineProps<{ items: InspirationSubscriptionItem[] }>();
const emit = defineEmits<{
  expand: [item: InspirationSubscriptionItem];
  open: [item: InspirationSubscriptionItem];
  original: [item: InspirationSubscriptionItem];
}>();

function posterUrl(item: InspirationSubscriptionItem) {
  return item.coverSourceUrl
    || inspirationMediaPosterUrl(item, "video")
    || inspirationMediaUrl(item, "image")
    || item.platformLogoSourceUrl
    || "";
}

const pendingKey = ref("");
let hoverTimer: number | undefined;
const { activeVideoKey, activateVideo, deactivateVideo } = useActiveMediaController();

function videoMedia(item: InspirationSubscriptionItem) {
  return (item.mediaPreview || []).find((media) => media.type === "video");
}

function beginPreview(item: InspirationSubscriptionItem) {
  const media = videoMedia(item);
  if (!media?.playbackAvailable || !["direct", "embed"].includes(media.playbackMode)) return;
  clearPreviewTimer();
  pendingKey.value = String(item.itemId);
  hoverTimer = window.setTimeout(() => {
    const key = String(item.itemId);
    if (pendingKey.value !== key) return;
    activateVideo(key, () => {
      if (activeVideoKey.value === key) activeVideoKey.value = "";
    });
  }, VIDEO_PREVIEW_DELAY_MS);
}

function endPreview(item: InspirationSubscriptionItem) {
  pendingKey.value = "";
  clearPreviewTimer();
  deactivateVideo(String(item.itemId));
}

function clearPreviewTimer() {
  if (hoverTimer !== undefined) window.clearTimeout(hoverTimer);
  hoverTimer = undefined;
}

function onWindowChange(keys: Array<string | number>) {
  if (activeVideoKey.value && !keys.some((key) => String(key) === activeVideoKey.value)) {
    pendingKey.value = "";
    clearPreviewTimer();
    deactivateVideo(activeVideoKey.value);
  }
}

onBeforeUnmount(() => {
  clearPreviewTimer();
  deactivateVideo();
});
</script>

<template>
  <BoundedVirtualFeed
    :items="items"
    class-name="inspiration-video-grid"
    :estimate-size="210"
    :gap="14"
    :item-key="(item) => item.itemId"
    :max-lanes="4"
    :media-aspect-ratio="16 / 9"
    :overscan="8"
    @window-change="onWindowChange"
  >
    <template #default="{ item }">
    <article
      :class="{ unread: item.unread }"
      role="button"
      tabindex="0"
      @mouseenter="beginPreview(item)"
      @mouseleave="endPreview(item)"
      @click="emit('open', item)"
      @keydown.enter.prevent="emit('open', item)"
    >
      <div class="inspiration-video-poster">
        <video
          v-if="activeVideoKey === String(item.itemId) && videoMedia(item)?.playbackMode === 'direct'"
          :src="videoMedia(item)?.playbackUrl || videoMedia(item)?.sourceUrl"
          :poster="posterUrl(item)"
          autoplay
          muted
          loop
          playsinline
          preload="none"
        ></video>
        <iframe
          v-else-if="activeVideoKey === String(item.itemId) && videoMedia(item)?.playbackMode === 'embed'"
          :src="videoMedia(item)?.playbackUrl"
          :title="item.title"
          allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture; web-share"
          allowfullscreen
          aria-hidden="true"
          loading="eager"
          referrerpolicy="strict-origin-when-cross-origin"
          tabindex="-1"
        ></iframe>
        <img
          v-else-if="posterUrl(item)"
          :src="posterUrl(item)"
          :alt="item.title"
          loading="lazy"
          referrerpolicy="no-referrer"
        />
        <Video v-else aria-hidden="true" />
        <span v-if="activeVideoKey !== String(item.itemId)"><Play aria-hidden="true" /></span>
        <i v-if="item.unread" aria-label="未读"></i>
        <div class="inspiration-media-card-actions" @click.stop>
          <AppButton type="text" size="small" aria-label="查看原文" title="查看原文" @click="emit('original', item)">
            <ExternalLink aria-hidden="true" />
          </AppButton>
          <AppButton type="text" size="small" aria-label="话题拓展" title="话题拓展" @click="emit('expand', item)">
            <Sparkles aria-hidden="true" />
          </AppButton>
        </div>
      </div>
      <h2>{{ item.title }}</h2>
      <p>{{ item.channelName }} · {{ formatInspirationFeedTime(item.publishedTime || item.feedTime) }}</p>
    </article>
    </template>
  </BoundedVirtualFeed>
</template>
