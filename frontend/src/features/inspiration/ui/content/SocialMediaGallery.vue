<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, useId, watch } from "vue";
import { Image as ImageIcon, Play } from "lucide-vue-next";

import { AppImagePreviewModal } from "@/shared/ui";
import type { InspirationMedia, InspirationTargetId } from "../../api";
import { requiresInspirationMediaStream } from "../../api/subscription.api";
import { useSubscriptionPreviewMedia } from "../../model/useSubscriptionPreviewMedia";
import SubscriptionVideo from "./SubscriptionVideo.vue";
import SocialImageStrip from "./SocialImageStrip.vue";
import { canDiscoverXVideoRenditions, distinctVideoAssets, videoAspectRatio, xVideoRenditions } from "../../lib/x-video-renditions";
import { disableEmbeddedMediaAutoplay } from "../../lib/subscription-content-sanitizer";
import { useActiveMediaController } from "../../model/useActiveMediaController";

const props = withDefaults(
  defineProps<{
    excludedUrls?: string[] | undefined;
    itemId?: InspirationTargetId | undefined;
    hasMoreMedia?: boolean | undefined;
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

const previewUrl = ref("");
const galleryId = useId();
const ownedVideoKey = ref("");
const { activeVideoKey, activateVideo, deactivateVideo } = useActiveMediaController();
const previewOpen = computed({
  get: () => Boolean(previewUrl.value),
  set: (open: boolean) => {
    if (!open) previewUrl.value = "";
  },
});
function galleryMedia(items: InspirationMedia[]) {
  const excludedUrls = new Set(props.excludedUrls.map((value) => String(value || "").trim()).filter(Boolean));
  const posterUrls = new Set(
    items
      .filter((item) => item.type === "video")
      .map((item) => String(item.posterUrl || "").trim())
      .filter(Boolean)
  );
  return items
    .filter((item) => item.type === "video" || item.type === "image" || item.type === "audio")
    .filter((item) => item.type !== "image" || !posterUrls.has(String(item.sourceUrl || "").trim()))
    .filter(
      (item) =>
        ![item.sourceUrl, item.playbackUrl]
          .map((value) => String(value || "").trim())
          .some((value) => value && excludedUrls.has(value))
    );
}
const visible = computed(() => {
  const media = distinctVideoAssets(galleryMedia(props.media));
  return props.limit > 0 ? media.slice(0, props.limit) : media;
});
const { completeMedia, load, cancel } = useSubscriptionPreviewMedia(() => props.itemId);
const imageUrls = computed(() => [...new Set(galleryMedia(completeMedia.value || props.media)
  .flatMap(item => item.type === "image" && item.sourceUrl ? [item.sourceUrl] : []))]);
const strip = computed(() => imageUrls.value.length > 1 ||
  (imageUrls.value.length === 1 && props.hasMoreMedia && !completeMedia.value));
watch(() => props.itemId, () => { previewUrl.value = ""; });
async function openImage(url: string) {
  previewUrl.value = url;
  await loadCompleteMedia();
}
async function loadCompleteMedia() {
  if (props.hasMoreMedia) await load();
}

function directVideoUrl(media: InspirationMedia): string {
  if (!media.playbackAvailable || media.playbackMode !== "direct") return "";
  if (String(props.itemId).startsWith("preview-") && requiresInspirationMediaStream(media)) return "";
  return String(media.playbackUrl || media.sourceUrl || "").trim();
}

function videoRenditions(media: InspirationMedia) {
  const videos = galleryMedia(completeMedia.value || props.media).filter((item) => item.type === "video");
  return xVideoRenditions(media, videos).map((option) => option.media);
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

const measuredVideoRatios = reactive(new WeakMap<InspirationMedia, number>());

function updateVideoRatio(media: InspirationMedia, width: number, height: number) {
  if (width > 0 && height > 0) measuredVideoRatios.set(media, width / height);
}

function posterLoaded(media: InspirationMedia, event: Event) {
  if ((media.width && media.height) || measuredVideoRatios.has(media)) return;
  const poster = event.currentTarget as HTMLImageElement;
  updateVideoRatio(media, poster.naturalWidth, poster.naturalHeight);
}

function videoStyle(media: InspirationMedia) {
  const ratio = measuredVideoRatios.get(media) ||
    videoAspectRatio(media) || 16 / 9;
  return { aspectRatio: String(ratio), "--video-ratio": ratio };
}

function videoKey(media: InspirationMedia): string {
  return `social:${galleryId}:${props.itemId}:${media.mediaKey}`;
}

function loadVideoRenditions(media: InspirationMedia) {
  if (canDiscoverXVideoRenditions(media) || (props.hasMoreMedia && requiresInspirationMediaStream(media))) void load();
}

function playVideo(media: InspirationMedia) {
  loadVideoRenditions(media);
  const key = videoKey(media);
  activateVideo(key, () => { ownedVideoKey.value = ""; });
  ownedVideoKey.value = key;
}

onBeforeUnmount(() => {
  if (ownedVideoKey.value) deactivateVideo(ownedVideoKey.value);
});
</script>

<template>
  <SocialImageStrip v-if="strip" class="inspiration-social-images" :class="{ 'is-detail': mode === 'detail' }"
    :images="imageUrls" :more="!!hasMoreMedia && !completeMedia" :load="loadCompleteMedia" @open="openImage" />
  <div
    v-if="visible.some(item => !strip || item.type !== 'image')"
    class="inspiration-social-gallery"
    :class="[`count-${visible.length}`, { 'is-detail': mode === 'detail' }]"
  >
    <template v-for="mediaItem in visible.filter(item => !strip || item.type !== 'image')" :key="mediaItem.mediaKey">
      <button
        v-if="mediaItem.type === 'image'"
        type="button"
        class="inspiration-social-gallery-image"
        aria-label="查看图片详情"
        :disabled="!mediaItem.sourceUrl"
        @click.stop="openImage(mediaItem.sourceUrl || '')"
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
        :style="videoStyle(mediaItem)"
        @click.stop
        @keydown.stop
      >
        <slot v-if="(mode === 'detail' || activeVideoKey === videoKey(mediaItem)) && directVideoUrl(mediaItem)"
          name="active-video" :item="mediaItem" :renditions="videoRenditions(mediaItem)"
          :on-dimensions="(video: HTMLVideoElement) => updateVideoRatio(mediaItem, video.videoWidth, video.videoHeight)"
          :cancel="() => deactivateVideo(videoKey(mediaItem))">
        <SubscriptionVideo
          :item-id="itemId"
          :media="mediaItem"
          :renditions="videoRenditions(mediaItem)"
          @cancel-load="mode === 'preview' && cancel()"
          @restart-load="mode === 'preview' && loadVideoRenditions(mediaItem)"
          @dimensions="video => updateVideoRatio(mediaItem, video.videoWidth, video.videoHeight)"
          :poster="mediaItem.posterUrl"
          :aria-label="mediaItem.title || '订阅视频'"
          controls
          :autoplay="mode === 'preview'"
          :play-on-open="mode === 'preview'"
          playsinline
        />
        </slot>
        <iframe
          v-else-if="embedVideoUrl(mediaItem) && (mode === 'detail' || activeVideoKey === videoKey(mediaItem))"
          :src="embedVideoUrl(mediaItem)"
          :title="mediaItem.title || '订阅视频'"
          allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture; web-share"
          allowfullscreen
          :loading="mode === 'preview' ? 'eager' : 'lazy'"
          referrerpolicy="strict-origin-when-cross-origin"
        ></iframe>
        <button
          v-else-if="mode === 'preview' && (directVideoUrl(mediaItem) || embedVideoUrl(mediaItem))"
          type="button" class="inspiration-social-gallery-media-fallback" aria-label="播放视频"
          @click="playVideo(mediaItem)"
        >
          <img v-if="mediaItem.posterUrl" :src="mediaItem.posterUrl" @load="posterLoaded(mediaItem, $event)" alt="" referrerpolicy="no-referrer" />
          <span class="inset-0 m-auto"><Play aria-hidden="true" /></span>
        </button>
        <div v-else class="inspiration-social-gallery-media-fallback">
          <img
            v-if="mediaItem.posterUrl"
            :src="mediaItem.posterUrl"
            @load="posterLoaded(mediaItem, $event)"
            :alt="mediaItem.title || '订阅视频'"
            referrerpolicy="no-referrer"
          />
          <ImageIcon v-else aria-hidden="true" />
          <p class="inspiration-social-gallery-media-status">
            该视频暂不支持站内播放，可通过查看原文访问来源页面。
          </p>
        </div>
        <img v-if="mode === 'detail' && mediaItem.playbackAvailable && mediaItem.posterUrl
          && !(mediaItem.width && mediaItem.height) && !measuredVideoRatios.has(mediaItem)"
          style="display: none" :src="mediaItem.posterUrl" alt="" referrerpolicy="no-referrer" @load="posterLoaded(mediaItem, $event)" />
      </div>
    </template>
  </div>

  <AppImagePreviewModal v-if="previewOpen" v-model:open="previewOpen" v-model:src="previewUrl"
    :images="imageUrls" fit-image title="图片详情" />
</template>
