<script setup lang="ts">
import { ref, watch } from "vue";

import { getInspirationMediaPlayback, requiresInspirationMediaStream } from "../../api/subscription.api";
import type { InspirationMedia, InspirationTargetId } from "../../api";

defineOptions({ inheritAttrs: false });
const props = defineProps<{
  itemId?: InspirationTargetId | undefined;
  media: InspirationMedia;
}>();
const source = ref("");
const failed = ref(false);
const refreshAttempt = ref(0);

watch(() => [props.itemId, props.media, refreshAttempt.value] as const, async ([itemId, media], _, onCleanup) => {
  const controller = new AbortController();
  onCleanup(() => controller.abort());
  failed.value = false;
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
    v-bind="$attrs"
    :src="source || undefined"
    preload="none"
    playsinline
    @error="playbackFailed"
  ></video>
  <div v-else class="inspiration-detail-media-fallback inspiration-social-gallery-media-fallback" role="status">
    <p class="inspiration-social-gallery-media-status">视频加载失败，可通过查看原文访问来源页面。</p>
  </div>
</template>
