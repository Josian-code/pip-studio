<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from "vue";
import { Image as ImageIcon, Play } from "lucide-vue-next";

import { AppImagePreviewModal } from "@/shared/ui";
import type { InspirationMedia, InspirationTargetId } from "../../api";
import SubscriptionVideo from "./SubscriptionVideo.vue";
import { disableEmbeddedMediaAutoplay } from "../../lib/subscription-content-sanitizer";
import { useActiveMediaController } from "../../model/useActiveMediaController";

const VIDEO_PREVIEW_DELAY_MS = 180;

const props = withDefaults(
  defineProps<{
    excludedUrls?: string[] | undefined;
    itemId?: InspirationTargetId | undefined;
    limit?: number | undefined;
    media?: InspirationMedia[] | undefined;
    mode?: "preview" | "detail" | undefined;
  }>(),
  {
    excludedUrls: () => [],
    limit: 4,
    media: () => [],
    mode: "preview",
  }
);
const emit = defineEmits<{ select: [media: InspirationMedia] }>();

const previewUrl = ref("");
const pendingVideoKey = ref("");
const ownedVideoKey = ref("");
let hoverTimer: number | undefined;
const { activeVideoKey, activateVideo, deactivateVideo } = useActiveMediaController();
const previewOpen = computed({
  get: () => Boolean(previewUrl.value),
  set: (open: boolean) => {
    if (!open) previewUrl.value = "";
  },
});
const visible = computed(() => {
  const excludedUrls = new Set(props.excludedUrls.map((value) => String(value || "").trim()).filter(Boolean));
  const posterUrls = new Set(
    props.media
      .filter((item) => item.type === "video")
      .map((item) => String(item.posterUrl || "").trim())
      .filter(Boolean)
  );
  const media = props.media
    .filter((item) => item.type === "video" || item.type === "image" || item.type === "audio")
    .filter((item) => item.type !== "image" || !posterUrls.has(String(item.sourceUrl || "").trim()))
    .filter(
      (item) =>
        ![item.sourceUrl, item.playbackUrl]
          .map((value) => String(value || "").trim())
          .some((value) => value && excludedUrls.has(value))
    );
  return props.limit > 0 ? media.slice(0, props.limit) : media;
});

function selectMedia(media: InspirationMedia) {
  if (props.mode === "preview") {
    emit("select", media);
    return;
  }
  previewUrl.value = media.sourceUrl || "";
}

function selectVideo(media: InspirationMedia) {
  if (props.mode === "preview") emit("select", media);
}

function directVideoUrl(media: InspirationMedia): string {
  if (!media.playbackAvailable || media.playbackMode !== "direct") return "";
  return String(media.playbackUrl || media.sourceUrl || "").trim();
}

function embedVideoUrl(media: InspirationMedia): string {
  if (!media.playbackAvailable || media.playbackMode !== "embed") return "";
  const source = String(media.playbackUrl || "").trim();
  if (!source || props.mode === "preview") return source;
  return disableEmbeddedMediaAutoplay(source);
}

function directAudioUrl(media: InspirationMedia): string {
  if (!media.playbackAvailable || media.playbackMode !== "direct") return "";
  return String(media.playbackUrl || media.sourceUrl || "").trim();
}

function mediaStyle(media: InspirationMedia) {
  const width = Number(media.width || 0);
  const height = Number(media.height || 0);
  const ratio = width > 0 && height > 0 ? width / height : media.type === "video" ? 16 / 9 : 0;
  if (ratio <= 0) return {};
  return {
    aspectRatio: `${ratio}`,
    maxWidth: props.mode === "preview" ? "100%" : undefined,
    width: props.mode === "preview" ? `${Math.min(640, Math.round(360 * ratio))}px` : undefined,
  };
}

function videoKey(media: InspirationMedia): string {
  return `social:${media.mediaKey}`;
}

function beginVideoPreview(media: InspirationMedia) {
  if (props.mode !== "preview" || !directVideoUrl(media) && !embedVideoUrl(media)) return;
  clearPreviewTimer();
  const key = videoKey(media);
  pendingVideoKey.value = key;
  hoverTimer = window.setTimeout(() => {
    if (pendingVideoKey.value !== key) return;
    ownedVideoKey.value = key;
    activateVideo(key, () => {
      if (activeVideoKey.value === key) activeVideoKey.value = "";
    });
  }, VIDEO_PREVIEW_DELAY_MS);
}

function endVideoPreview(media: InspirationMedia) {
  pendingVideoKey.value = "";
  clearPreviewTimer();
  deactivateVideo(videoKey(media));
  if (ownedVideoKey.value === videoKey(media)) ownedVideoKey.value = "";
}

function clearPreviewTimer() {
  if (hoverTimer !== undefined) window.clearTimeout(hoverTimer);
  hoverTimer = undefined;
}

onBeforeUnmount(() => {
  clearPreviewTimer();
  if (ownedVideoKey.value) deactivateVideo(ownedVideoKey.value);
});
</script>

<template>
  <div
    v-if="visible.length"
    class="inspiration-social-gallery"
    :class="[`count-${visible.length}`, { 'is-detail': mode === 'detail' }]"
  >
    <template v-for="mediaItem in visible" :key="mediaItem.mediaKey">
      <button
        v-if="mediaItem.type === 'image'"
        type="button"
        class="inspiration-social-gallery-image"
        :style="mediaStyle(mediaItem)"
        aria-label="查看图片详情"
        @click.stop="selectMedia(mediaItem)"
      >
        <img
          v-if="mediaItem.sourceUrl"
          :src="mediaItem.sourceUrl"
          :alt="mediaItem.title || '订阅媒体'"
          loading="lazy"
          referrerpolicy="no-referrer"
        />
        <ImageIcon v-else aria-hidden="true" />
      </button>
      <div v-else-if="mediaItem.type === 'audio'" class="inspiration-social-gallery-media is-audio" @click.stop>
        <audio
          v-if="directAudioUrl(mediaItem)"
          :src="directAudioUrl(mediaItem)"
          :aria-label="mediaItem.title || '订阅音频'"
          controls
          preload="none"
        ></audio>
        <div v-else class="inspiration-social-gallery-media-fallback">
          <p v-if="mode === 'detail'" class="inspiration-social-gallery-media-status">
            该音频暂不支持站内播放，可通过查看原文访问来源页面。
          </p>
          <span v-else><Play aria-hidden="true" /></span>
        </div>
      </div>
      <div
        v-else
        class="inspiration-social-gallery-media is-video"
        :style="mediaStyle(mediaItem)"
        :role="mode === 'preview' ? 'button' : undefined"
        :tabindex="mode === 'preview' ? 0 : undefined"
        @mouseenter="beginVideoPreview(mediaItem)"
        @mouseleave="endVideoPreview(mediaItem)"
        @click.stop="selectVideo(mediaItem)"
        @keydown.enter.prevent.stop="selectVideo(mediaItem)"
      >
        <SubscriptionVideo
          v-if="mode === 'detail' && directVideoUrl(mediaItem)"
          :item-id="itemId"
          :media="mediaItem"
          :poster="mediaItem.posterUrl"
          :aria-label="mediaItem.title || '订阅视频'"
          controls
          playsinline
        />
        <SubscriptionVideo
          v-else-if="activeVideoKey === videoKey(mediaItem) && directVideoUrl(mediaItem)"
          :item-id="itemId"
          :media="mediaItem"
          :poster="mediaItem.posterUrl"
          :aria-label="mediaItem.title || '订阅视频预览'"
          autoplay
          loop
          muted
          playsinline
          preload="none"
        />
        <iframe
          v-else-if="embedVideoUrl(mediaItem) && (mode === 'detail' || activeVideoKey === videoKey(mediaItem))"
          :src="embedVideoUrl(mediaItem)"
          :title="mediaItem.title || '订阅视频'"
          allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture; web-share"
          allowfullscreen
          :loading="mode === 'preview' ? 'eager' : 'lazy'"
          referrerpolicy="strict-origin-when-cross-origin"
        ></iframe>
        <div v-else class="inspiration-social-gallery-media-fallback">
          <img
            v-if="mediaItem.posterUrl"
            :src="mediaItem.posterUrl"
            :alt="mediaItem.title || '订阅视频'"
            referrerpolicy="no-referrer"
          />
          <ImageIcon v-else aria-hidden="true" />
          <p v-if="mode === 'detail'" class="inspiration-social-gallery-media-status">
            该视频暂不支持站内播放，可通过查看原文访问来源页面。
          </p>
          <span v-else><Play aria-hidden="true" /></span>
        </div>
      </div>
    </template>
  </div>

  <AppImagePreviewModal v-if="mode === 'detail'" v-model:open="previewOpen" :src="previewUrl" title="图片详情" />
</template>
