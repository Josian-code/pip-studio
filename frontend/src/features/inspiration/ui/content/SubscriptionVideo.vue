<script setup lang="ts">
import { ref, watch } from "vue";
import { LoaderCircle } from "lucide-vue-next";
import VideoLoadingCancel from "./VideoLoadingCancel.vue";

import { getInspirationMediaPlayback, requiresInspirationMediaStream } from "../../api/subscription.api";
import type { InspirationMedia, InspirationTargetId } from "../../api";

defineOptions({ inheritAttrs: false });
const props = defineProps<{
  autoplay?: boolean;
  controls?: boolean;
  cancellable?: boolean;
  itemId?: InspirationTargetId | undefined;
  media: InspirationMedia;
}>();
const source = ref("");
const video = ref<HTMLVideoElement>();
const emit = defineEmits<{ cancel: []; dimensions: [video: HTMLVideoElement] }>();
function cancelLoad() {
  if (video.value?.hasAttribute("src")) {
    video.value.removeAttribute("src");
    video.value.load();
  }
  emit("cancel");
}
const failed = ref(false);
const buffering = ref(true);
const refreshAttempt = ref(0);
watch([() => props.itemId, () => props.media.mediaKey], () => {
  refreshAttempt.value = 0;
});

watch([
  () => props.itemId, () => props.media.mediaKey, () => props.media.sourceUrl,
  () => props.media.playbackUrl, () => requiresInspirationMediaStream(props.media), refreshAttempt,
], async (_, __, onCleanup) => {
  const { itemId } = props;
  const media = props.media;
  const controller = new AbortController();
  onCleanup(() => controller.abort());
  failed.value = false;
  buffering.value = true;
  source.value = "";
  if (!requiresInspirationMediaStream(media) || !itemId) {
    source.value = media.playbackUrl || media.sourceUrl || "";
    return;
  }
  try {
    const playback = await getInspirationMediaPlayback(itemId, media.mediaKey, controller.signal);
    if (controller.signal.aborted) return;
    source.value = playback.playbackUrl || "";
    failed.value = !source.value;
  } catch {
    if (!controller.signal.aborted) failed.value = true;
  }
}, { immediate: true });

function playbackFailed() {
  if (props.itemId && requiresInspirationMediaStream(props.media) && refreshAttempt.value === 0) {
    refreshAttempt.value++;
  } else {
    failed.value = true;
  }
}
</script>

<template>
  <video
    v-if="!failed"
    ref="video"
    v-bind="$attrs"
    :src="source || undefined"
    :autoplay="autoplay"
    :controls="controls && Boolean(source) && !(cancellable && buffering)"
    :preload="autoplay ? 'auto' : 'none'"
    playsinline
    @resize="video && emit('dimensions', video)"
    @playing="buffering = false"
    @canplay="cancellable && (buffering = false)"
    @waiting="buffering = true"
    @error="playbackFailed"
  ></video>
  <div v-else class="inspiration-detail-media-fallback inspiration-social-gallery-media-fallback" role="status">
    <p class="inspiration-social-gallery-media-status">视频加载失败，可通过查看原文访问来源页面。</p>
  </div>
  <VideoLoadingCancel v-if="cancellable && buffering && !failed" @cancel="cancelLoad" />
  <span
    v-else-if="buffering && !failed && autoplay && (!controls || !source)"
    class="pointer-events-none absolute inset-0 grid place-items-center"
    role="status"
    aria-label="视频加载中"
  >
    <LoaderCircle class="size-8 rounded-full bg-black/60 p-1.5 text-white motion-safe:animate-spin" aria-hidden="true" />
  </span>
</template>
