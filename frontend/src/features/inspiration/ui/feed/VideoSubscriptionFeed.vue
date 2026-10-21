<script setup lang="ts">
import { onBeforeUnmount, ref } from "vue";
import { ExternalLink, Play, Sparkles } from "lucide-vue-next";

import { AppButton } from "@/shared/ui";
import type { InspirationSubscriptionItem } from "../../api";
import {
  formatInspirationFeedTime,
  inspirationMediaPosterUrl,
  inspirationMediaUrl,
} from "../../model/feed-presentation";
import { useActiveMediaController } from "../../model/useActiveMediaController";
import HotspotCover from "../../hotspot/ui/HotspotCover.vue";
import BoundedVirtualFeed from "./BoundedVirtualFeed.vue";
import SubscriptionVideo from "../content/SubscriptionVideo.vue";

/** 桌面端悬浮预览延迟，避免鼠标掠过卡片时创建第三方播放器。 */
const VIDEO_PREVIEW_DELAY_MS = 180;

defineProps<{ items: InspirationSubscriptionItem[] }>();
const emit = defineEmits<{
  windowChange: [keys: Array<string | number>];
  create: [item: InspirationSubscriptionItem];
  open: [item: InspirationSubscriptionItem];
  original: [item: InspirationSubscriptionItem];
}>();

function contentPosterUrl(item: InspirationSubscriptionItem) {
  return item.coverSourceUrl
    || inspirationMediaPosterUrl(item, "video")
    || inspirationMediaUrl(item, "image")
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
    preserve-anchor
    :items="items"
    class-name="inspiration-video-grid"
    :estimate-size="210"
    :gap="14"
    :item-key="(item) => item.itemId"
    :max-lanes="4"
    :media-aspect-ratio="16 / 9"
    :overscan="8"
    @window-change="(keys) => { onWindowChange(keys); emit('windowChange', keys); }"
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
        <SubscriptionVideo
          v-if="activeVideoKey === String(item.itemId) && videoMedia(item)?.playbackMode === 'direct'"
          :item-id="item.itemId"
          :media="videoMedia(item)!"
          :poster="contentPosterUrl(item)"
          autoplay
          muted
          loop
          playsinline
          preload="none"
        />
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
        <HotspotCover
          v-else
          class="inspiration-subscription-cover"
          :cover-url="contentPosterUrl(item)"
          :platform-logo-url="item.platformLogoSourceUrl"
          :platform-name="item.platformName || item.channelName"
          :title="item.title"
        />
        <span v-if="activeVideoKey !== String(item.itemId)"><Play aria-hidden="true" /></span>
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
      <p>{{ item.channelName }} · {{ formatInspirationFeedTime(item.publishedTime || item.feedTime) }}</p>
    </article>
    </template>
  </BoundedVirtualFeed>
</template>
