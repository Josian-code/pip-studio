<script lang="ts">
// Only retain the last resolved URL for an immediate transition within the same signed-in session.
interface PlaybackGrant { key: string; url: string; until: number }
let recentStream: PlaybackGrant | undefined;
// 从订阅列表打开详情时，短暂保留一个已暂停的原生播放器，连同浏览器已解码的画面和缓冲。
let previewPlayer: { element: HTMLVideoElement; playing: boolean } | undefined;
let releaseTimer: number | undefined;

function releasePreview() {
  window.clearTimeout(releaseTimer);
  previewPlayer?.element.removeAttribute("src");
  previewPlayer?.element.load();
  previewPlayer = undefined;
}
</script>

<script setup lang="ts">
import { computed, inject, onBeforeUnmount, onMounted, ref, shallowRef, watch, watchPostEffect, type Ref } from "vue";
import { Play } from "lucide-vue-next";
import { readAuthToken } from "@/shared/api/auth-token";

import type { UserSessionPayload } from "@/features/user";
import { getInspirationMediaPlayback, requiresInspirationMediaStream } from "../../api/subscription.api";
import type { InspirationMedia, InspirationTargetId } from "../../api";
import { videoRenditionGroupKey, xVideoRenditionLabel } from "../../lib/x-video-renditions";
import VideoLoadingCancel from "./VideoLoadingCancel.vue";
import {
  rememberSubscriptionVideoProgress,
  clearSubscriptionVideoProgress,
  readSubscriptionVideoProgress,
  subscriptionVideoProgressKey,
} from "../../model/subscriptionVideoProgress";

defineOptions({ inheritAttrs: false });
const props = defineProps<{
  autoplay?: boolean;
  playOnOpen?: boolean;
  controls?: boolean;
  muted?: boolean;
  poster?: string | undefined;
  ariaLabel?: string | undefined;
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
const host = shallowRef<HTMLElement>();
const video = shallowRef<HTMLVideoElement>();
const emit = defineEmits<{ dimensions: [video: HTMLVideoElement]; cancelLoad: []; restartLoad: []; pause: []; error: [] }>();
const failed = ref(false);
const refreshAttempt = ref(0);
const pendingResume = ref<{ currentTime: number; wasPlaying: boolean; muted: boolean; volume?: number | undefined }>();
const startAutomatically = ref(false);
const isXVideo = computed(() => requiresInspirationMediaStream(activeMedia.value));
const buffering = ref(false);
const cancelled = ref(false);
const bufferWhilePaused = ref(false);
const downloading = ref(false);
const pausedDownload = computed(() => bufferWhilePaused.value && !startAutomatically.value && downloading.value);
const loading = computed(() => isXVideo.value && !failed.value && !cancelled.value
  && (buffering.value || !source.value || pausedDownload.value));
// 续播和 Range 切换会短暂触发 waiting，避免反复隐藏原生控件、闪现取消按钮。
const showLoadingCancel = ref(false);
watch(loading, (pending, _, onCleanup) => {
  if (!pending) {
    showLoadingCancel.value = false;
    return;
  }
  const timer = window.setTimeout(() => { showLoadingCancel.value = true; }, 250);
  onCleanup(() => window.clearTimeout(timer));
}, { immediate: true });
const session = inject<Ref<UserSessionPayload | null> | null>("shellSession", null);
const progressKey = computed(() => subscriptionVideoProgressKey(session?.value?.activeWorkspaceId,
  session?.value?.authenticated ? session.value.user?.id : undefined, props.itemId ?? props.quoteId, props.media));
const asset = computed(() => videoRenditionGroupKey(props.media));
let grant: PlaybackGrant | undefined;
let transferred: HTMLVideoElement | undefined;
let boundKey = "";
let boundMediaKey = "";
let lastCheckpoint = 0;

watch([progressKey, () => props.itemId, asset], () => {
  const saved = readSubscriptionVideoProgress(progressKey.value);
  preferredMediaKey.value = saved?.mediaKey || "";
  cancelled.value = false;
  bufferWhilePaused.value = (saved?.currentTime ?? 0) > 0;
}, { immediate: true });
watch([progressKey, () => props.itemId, () => activeMedia.value.mediaKey], () => {
  refreshAttempt.value = 0;
});

watch([
  progressKey, () => props.itemId, asset, () => activeMedia.value.mediaKey, () => activeMedia.value.sourceUrl,
  () => activeMedia.value.playbackUrl, isXVideo, refreshAttempt, cancelled,
], async ([key, itemId, group], previous, onCleanup) => {
  if (cancelled.value) return;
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
      wasPlaying: props.playOnOpen || (saved.wasPlaying ?? !!props.autoplay), muted: saved.muted ?? false, volume: saved.volume } : undefined;
  }
  startAutomatically.value = pendingResume.value?.wasPlaying ?? !!props.autoplay;
  buffering.value = startAutomatically.value;
  downloading.value = false;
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
  if (!isXVideo.value || !itemId) {
    source.value = resumeSource(media.playbackUrl || media.sourceUrl || "");
    return;
  }
  const token = readAuthToken()?.tokenValue;
  const streamKey = key && token ? JSON.stringify([key, token, media.mediaKey, media.sourceUrl]) : "";
  if (!refreshAttempt.value && streamKey && recentStream?.key === streamKey && recentStream.until > Date.now()) {
    grant = recentStream;
    recentStream = undefined;
    if (!props.autoplay && !player && previewPlayer && !previewPlayer.element.error && !previewPlayer.element.ended) {
      transferred = previewPlayer.element;
      startAutomatically.value = previewPlayer.playing;
      previewPlayer = undefined;
      window.clearTimeout(releaseTimer);
      source.value = transferred.getAttribute("src") || grant.url;
      return;
    }
    releasePreview();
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

// 浏览器只在原生节点不变、src 不重写时保留已读取的媒体分片。
watchPostEffect(() => {
  const container = host.value;
  if (!container) return;
  const resumed = transferred;
  const player = resumed ?? video.value ?? container.ownerDocument.createElement("video");
  if (player.parentElement !== container) {
    if (!resumed) player.muted = !!props.muted;
    player.playsInline = true;
    container.appendChild(player);
    video.value = player;
  }
  const controls = !!props.controls && !cancelled.value;
  const autoplay = startAutomatically.value && !pendingResume.value;
  const preload = startAutomatically.value || (isXVideo.value && bufferWhilePaused.value) ? "auto" : props.controls ? "metadata" : "none";
  if (player.controls !== controls) player.controls = controls;
  if (player.autoplay !== autoplay) player.autoplay = autoplay;
  if (player.preload !== preload) player.preload = preload;
  player.classList.toggle("subscription-video-loading", showLoadingCancel.value);
  if (props.ariaLabel) player.setAttribute("aria-label", props.ariaLabel);
  else player.removeAttribute("aria-label");
  if (props.poster && player.getAttribute("poster") !== props.poster) player.poster = props.poster;
  if (!props.poster) player.removeAttribute("poster");
  if (source.value && player.getAttribute("src") !== source.value) player.src = source.value;
  if (!source.value && player.hasAttribute("src")) {
    player.removeAttribute("src");
    player.load();
  }
  if (resumed) {
    transferred = undefined;
    pendingResume.value = undefined;
    buffering.value = startAutomatically.value && player.readyState < HTMLMediaElement.HAVE_FUTURE_DATA;
    if (player.videoWidth) emit("dimensions", player);
    if (startAutomatically.value) resumePlayback(player);
  }
});

function cancelLoading() {
  const player = video.value;
  if (!player) return;
  const resume = pendingResume.value ?? { currentTime: player.currentTime, muted: player.muted, volume: player.volume };
  pendingResume.value = { ...resume, wasPlaying: false };
  rememberSubscriptionVideoProgress(boundKey, resume.currentTime, boundMediaKey, pendingResume.value);
  cancelled.value = true;
  buffering.value = false;
  bufferWhilePaused.value = false;
  startAutomatically.value = false;
  refreshAttempt.value = 0;
  source.value = "";
  emit("cancelLoad");
}

function restartPlayback() {
  if (pendingResume.value) pendingResume.value.wasPlaying = true;
  cancelled.value = false;
  emit("restartLoad");
}

function playbackStarted() {
  startAutomatically.value = true;
  bufferWhilePaused.value = true;
  buffering.value = (video.value?.readyState ?? 0) < HTMLMediaElement.HAVE_FUTURE_DATA;
}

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
  if (progress?.wasPlaying) resumePlayback(player);
}

function resumePlayback(player: HTMLVideoElement) {
  void player.play().catch((error: unknown) => {
    if (player.parentElement !== host.value || !player.isConnected || !(error instanceof DOMException) || error.name !== "NotAllowedError") return;
    player.muted = true;
    rememberSubscriptionVideoProgress(boundKey, player.currentTime, boundMediaKey, {
      wasPlaying: true, muted: true,
    });
    void player.play().catch(() => { startAutomatically.value = false; });
  });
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
  buffering.value = false;
  updateDownloadState();
  if (!player || player.ended || cancelled.value) return;
  emit("pause");
  const saved = readSubscriptionVideoProgress(boundKey);
  savePlaybackState(player.currentTime || saved?.currentTime || 0, false);
}

function updateDownloadState() {
  const player = video.value;
  downloading.value = !!player && !player.ended && player.networkState === HTMLMediaElement.NETWORK_LOADING;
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
  rememberProgress();
  if (grant && !failed.value && !cancelled.value && grant.until > Date.now()) {
    releasePreview();
    recentStream = grant;
    const player = video.value;
    if (props.autoplay && player && !pendingResume.value && !player.ended && !player.error
        && player.readyState >= HTMLMediaElement.HAVE_CURRENT_DATA) {
      previewPlayer = { element: player, playing: !player.paused };
      player.remove();
      player.pause();
      releaseTimer = window.setTimeout(releasePreview, 3000);
    }
  }
  window.removeEventListener("pagehide", rememberProgress);
  document.removeEventListener("visibilitychange", onVisibilityChange);
});

function playbackFailed() {
  if (cancelled.value || !source.value) return;
  if (props.itemId && isXVideo.value && refreshAttempt.value === 0) {
    refreshAttempt.value++;
  } else {
    failed.value = true;
    emit("error");
  }
}
</script>

<template>
  <Teleport v-if="!failed" :to="videoTarget || 'body'" :disabled="!videoTarget">
    <span
      ref="host"
      class="subscription-video-host"
      @play.capture="playbackStarted"
      @loadstart.capture="updateDownloadState"
      @progress.capture="updateDownloadState"
      @stalled.capture="updateDownloadState"
      @suspend.capture="updateDownloadState"
      @waiting.capture="buffering = startAutomatically"
      @timeupdate.capture="checkpoint"
      @pause.capture="playbackPaused"
      @seeked.capture="rememberProgress()"
      @ended.capture="downloading = false; buffering = false; startAutomatically = false; clearSubscriptionVideoProgress(boundKey)"
      @loadedmetadata.capture="metadataLoaded"
      @volumechange.capture="keepVolumeChoice"
      @resize.capture="video && emit('dimensions', video)"
      @playing.capture="startAutomatically = true; bufferWhilePaused = true; buffering = false"
      @canplay.capture="buffering = false; pendingResume && restorePlaybackPosition()"
      @error.capture="playbackFailed"
    ></span>
  </Teleport>
  <div v-else class="inspiration-detail-media-fallback inspiration-social-gallery-media-fallback" role="status">
    <p class="inspiration-social-gallery-media-status">视频加载失败，可通过查看原文访问来源页面。</p>
  </div>
  <template v-if="isXVideo && !failed">
    <VideoLoadingCancel v-if="showLoadingCancel" @cancel="cancelLoading" />
    <button v-if="cancelled" type="button" aria-label="播放视频" title="播放视频"
      class="absolute inset-0 z-10 m-auto grid size-12 place-items-center rounded-full bg-black/70 text-white"
      @click.stop="restartPlayback"><Play :size="20" aria-hidden="true" /></button>
    <select v-if="controls && availableRenditions.length > 1 && !cancelled" aria-label="视频清晰度" title="视频清晰度"
      class="absolute left-2 top-2 z-10 max-w-full cursor-pointer rounded bg-black/70 px-2 py-1 text-xs text-white [color-scheme:dark]"
      :value="activeMedia.mediaKey" @click.stop @change="preferredMediaKey = ($event.target as HTMLSelectElement).value">
      <option v-for="option in availableRenditions" :key="option.mediaKey" :value="option.mediaKey">
        {{ xVideoRenditionLabel(option) }}
      </option>
    </select>
  </template>
</template>

<style src="./subscription-video-controls.css"></style>
