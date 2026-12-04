<script lang="ts">
// Only retain the last resolved URL for an immediate transition within the same signed-in session.
interface PlaybackGrant { key: string; url: string; until: number }
let recentStream: PlaybackGrant | undefined;
</script>

<script setup lang="ts">
import { computed, inject, onBeforeUnmount, onMounted, ref, watch, type Ref } from "vue";
import { readAuthToken } from "@/shared/api/auth-token";

import type { UserSessionPayload } from "@/features/user";
import { getInspirationMediaPlayback, requiresInspirationMediaStream } from "../../api/subscription.api";
import type { InspirationMedia, InspirationTargetId } from "../../api";
import { videoRenditionGroupKey } from "../../lib/x-video-renditions";
import {
  rememberSubscriptionVideoProgress,
  clearSubscriptionVideoProgress,
  readSubscriptionVideoProgress,
  subscriptionVideoProgressKey,
} from "../../model/subscriptionVideoProgress";

defineOptions({ inheritAttrs: false });
const props = defineProps<{
  autoplay?: boolean;
  controls?: boolean;
  itemId?: InspirationTargetId | undefined;
  quoteId?: string | undefined;
  videoTarget?: HTMLElement | undefined;
  media: InspirationMedia;
  renditions?: InspirationMedia[] | undefined;
}>();
const availableRenditions = computed(() => props.renditions?.length ? props.renditions : [props.media]);
const preferredMediaKey = ref("");
const activeMedia = computed(() => availableRenditions.value.find(
  media => media.mediaKey === preferredMediaKey.value
) || availableRenditions.value[0] || props.media);
const source = ref("");
const video = ref<HTMLVideoElement>();
const emit = defineEmits<{ dimensions: [video: HTMLVideoElement] }>();
const failed = ref(false);
const refreshAttempt = ref(0);
const pendingResume = ref<{ currentTime: number; wasPlaying: boolean; muted: boolean; volume?: number | undefined }>();
const startAutomatically = ref(false);
const session = inject<Ref<UserSessionPayload | null> | null>("shellSession", null);
const progressKey = computed(() => subscriptionVideoProgressKey(session?.value?.activeWorkspaceId,
  session?.value?.authenticated ? session.value.user?.id : undefined, props.itemId ?? props.quoteId, props.media));
const asset = computed(() => videoRenditionGroupKey(props.media));
let grant: PlaybackGrant | undefined;
let boundKey = "";
let boundMediaKey = "";
let lastCheckpoint = 0;

watch([progressKey, () => props.itemId, asset], () => {
  const saved = readSubscriptionVideoProgress(progressKey.value);
  preferredMediaKey.value = saved?.mediaKey || "";
}, { immediate: true });
watch([progressKey, () => props.itemId, () => activeMedia.value.mediaKey], () => {
  refreshAttempt.value = 0;
});

watch([
  progressKey, () => props.itemId, asset, () => activeMedia.value.mediaKey, () => activeMedia.value.sourceUrl,
  () => activeMedia.value.playbackUrl, () => requiresInspirationMediaStream(activeMedia.value), refreshAttempt,
], async ([key, itemId, group], previous, onCleanup) => {
  const media = activeMedia.value;
  const player = video.value;
  const sameAsset = previous && key === previous[0] && itemId === previous[1] && group === previous[2];
  const position = player && source.value && !player.ended ? player.currentTime : 0;
  if (source.value) rememberProgress();
  if (sameAsset && !pendingResume.value && player) {
    pendingResume.value = { currentTime: position,
      wasPlaying: !player.paused || (startAutomatically.value && !player.readyState), muted: player.muted, volume: player.volume };
  } else if (!sameAsset) {
    const saved = readSubscriptionVideoProgress(key);
    pendingResume.value = saved ? { currentTime: saved.currentTime,
      wasPlaying: saved.wasPlaying ?? !!props.autoplay, muted: saved.muted ?? false, volume: saved.volume } : undefined;
  }
  startAutomatically.value = pendingResume.value?.wasPlaying ?? !!props.autoplay;
  boundKey = key;
  boundMediaKey = media.mediaKey;
  if (sameAsset && pendingResume.value) rememberSubscriptionVideoProgress(key, pendingResume.value.currentTime, media.mediaKey,
    { wasPlaying: pendingResume.value.wasPlaying, muted: pendingResume.value.muted, volume: pendingResume.value.volume });
  lastCheckpoint = 0;
  source.value = "";
  grant = undefined;
  const controller = new AbortController();
  onCleanup(() => controller.abort());
  failed.value = false;
  // A temporal fragment lets the browser seek on initial load, before downloading from zero.
  const resumeSource = (url: string) => {
    const start = pendingResume.value?.currentTime ?? 0;
    return url && start > 0 && !url.includes("#") ? url + "#t=" + start : url;
  };
  if (!requiresInspirationMediaStream(media) || !itemId) {
    source.value = resumeSource(media.playbackUrl || media.sourceUrl || "");
    return;
  }
  const token = readAuthToken()?.tokenValue;
  const streamKey = key && token ? JSON.stringify([key, token, media.mediaKey, media.sourceUrl]) : "";
  if (!refreshAttempt.value && streamKey && recentStream?.key === streamKey && recentStream.until > Date.now()) {
    grant = recentStream;
    recentStream = undefined;
    source.value = resumeSource(grant.url);
    return;
  }
  try {
    const playback = await getInspirationMediaPlayback(itemId, media.mediaKey, controller.signal);
    if (controller.signal.aborted) return;
    source.value = resumeSource(playback.playbackUrl || "");
    failed.value = !source.value;
    if (streamKey && playback.playbackUrl && playback.playbackExpiresAt) {
      // The service emits UTC LocalDateTime, without a timezone suffix.
      const utc = playback.playbackExpiresAt.replace(" ", "T");
      const expiry = /(?:Z|[+-]\d{2}:\d{2})$/i.test(utc) ? utc : utc + "Z";
      grant = { key: streamKey, url: playback.playbackUrl, until: Date.parse(expiry) - 5000 };
    }
  } catch {
    if (!controller.signal.aborted) failed.value = true;
  }
}, { immediate: true });

function metadataLoaded() {
  if (video.value?.videoWidth) emit("dimensions", video.value);
  restorePlaybackPosition();
}

function keepVolumeChoice() {
  if (pendingResume.value && video.value) {
    pendingResume.value.volume = video.value.volume;
    pendingResume.value.muted = video.value.muted;
  }
}

function restorePlaybackPosition() {
  const player = video.value;
  const progress = pendingResume.value;
  if (!player) return;
  const requestedTime = progress?.currentTime;
  if (requestedTime !== undefined) {
    const targetTime = Number.isFinite(player.duration) && player.duration > 0
      ? Math.min(requestedTime, Math.max(0, player.duration - 0.25))
      : requestedTime;
    try {
      if (Math.abs(player.currentTime - targetTime) > 0.05) player.currentTime = targetTime;
    } catch {
      return;
    }
  }
  if (progress) {
    pendingResume.value = undefined;
    player.muted = progress.muted;
    if (progress.volume !== undefined && progress.volume >= 0 && progress.volume <= 1) player.volume = progress.volume;
  }
  if (progress?.wasPlaying) {
    void player.play().catch((error: unknown) => {
      if (!player.isConnected || !(error instanceof DOMException) || error.name !== "NotAllowedError") return;
      player.muted = true;
      rememberSubscriptionVideoProgress(boundKey, player.currentTime, boundMediaKey, {
        wasPlaying: true, muted: true,
      });
      void player.play().catch(() => { startAutomatically.value = false; });
    });
  }
}

function savePlaybackState(time?: number, wasPlaying?: boolean, mediaKey = boundMediaKey) {
  const player = video.value;
  if (!player || !boundKey) return;
  rememberSubscriptionVideoProgress(boundKey, time ?? player.currentTime, mediaKey, {
    wasPlaying: wasPlaying ?? (!player.paused || (startAutomatically.value && !player.readyState)),
    muted: player.muted, volume: player.volume,
  });
}

function rememberProgress() {
  const player = video.value;
  if (!player || !source.value || pendingResume.value || player.ended) return;
  const wasPlaying = !player.paused || (startAutomatically.value && !player.readyState);
  const time = player.currentTime;
  if (time <= 0 && !wasPlaying) return;
  savePlaybackState(time, wasPlaying);
  lastCheckpoint = Date.now();
}

function playbackPaused() {
  if (pendingResume.value) return;
  const player = video.value;
  startAutomatically.value = false;
  if (!player || player.ended) return;
  const saved = readSubscriptionVideoProgress(boundKey);
  savePlaybackState(player.currentTime || saved?.currentTime || 0, false);
}

function checkpoint() {
  if (Date.now() - lastCheckpoint >= 5000) rememberProgress();
}

function onVisibilityChange() {
  if (document.hidden) rememberProgress();
}

onMounted(() => {
  window.addEventListener("pagehide", rememberProgress);
  document.addEventListener("visibilitychange", onVisibilityChange);
});
onBeforeUnmount(() => {
  if (grant && !failed.value && grant.until > Date.now()) recentStream = grant;
  rememberProgress();
  window.removeEventListener("pagehide", rememberProgress);
  document.removeEventListener("visibilitychange", onVisibilityChange);
});

function playbackFailed() {
  if (props.itemId && requiresInspirationMediaStream(activeMedia.value) && refreshAttempt.value === 0) {
    refreshAttempt.value++;
  } else {
    failed.value = true;
  }
}
</script>

<template>
  <Teleport v-if="!failed" :to="videoTarget || 'body'" :disabled="!videoTarget">
    <video
      ref="video"
      v-bind="$attrs"
      :src="source || undefined"
      :autoplay="startAutomatically && !pendingResume"
      :controls="controls"
      :preload="startAutomatically ? 'auto' : controls ? 'metadata' : 'none'"
      playsinline
      @play="startAutomatically = true"
      @timeupdate="checkpoint"
      @pause="playbackPaused"
      @seeked="rememberProgress()"
      @ended="startAutomatically = false; clearSubscriptionVideoProgress(boundKey)"
      @loadedmetadata="metadataLoaded"
      @volumechange="keepVolumeChoice"
      @resize="video && emit('dimensions', video)"
      @playing="startAutomatically = true"
      @canplay="pendingResume && restorePlaybackPosition()"
      @error="playbackFailed"
    ></video>
  </Teleport>
  <div v-else class="inspiration-detail-media-fallback inspiration-social-gallery-media-fallback" role="status">
    <p class="inspiration-social-gallery-media-status">视频加载失败，可通过查看原文访问来源页面。</p>
  </div>
</template>
