<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useId, watch } from "vue";
import { Play } from "lucide-vue-next";

import type { InspirationSubscriptionItem } from "../../api";
import { requiresInspirationMediaStream } from "../../api/subscription.api";
import HotspotCover from "../../hotspot/ui/HotspotCover.vue";
import { inspirationMediaPosterUrl, inspirationMediaUrl } from "../../model/feed-presentation";
import { useActiveMediaController } from "../../model/useActiveMediaController";
import { useSubscriptionPreviewMedia } from "../../model/useSubscriptionPreviewMedia";
import SubscriptionVideo from "../content/SubscriptionVideo.vue";
import { canDiscoverXVideoRenditions, videoAspectRatio, xVideoRenditions } from "../../lib/x-video-renditions";

const props = defineProps<{ item: InspirationSubscriptionItem; hovered?: boolean; clickToPlay?: boolean; logo?: string | undefined }>();
const { completeMedia, load, cancel } = useSubscriptionPreviewMedia(() => props.item.itemId);
const media = computed(() => (props.item.mediaPreview || []).find(m => m.type === "video" && m.playbackAvailable &&
    (!requiresInspirationMediaStream(m) || /^[1-9]\d*$/.test(String(props.item.itemId))) &&
    (m.playbackMode === "direct" ? (m.playbackUrl || m.sourceUrl) : m.playbackMode === "embed" && m.playbackUrl)));
const renditions = computed(() => media.value
  ? xVideoRenditions(media.value, completeMedia.value || props.item.mediaPreview || []).map(option => option.media) : []);
const poster = computed(() => props.item.coverSourceUrl || inspirationMediaPosterUrl(props.item, "video") || inspirationMediaUrl(props.item, "image"));
const actualRatio = ref<number>();
watch(() => [props.item.itemId, media.value?.mediaKey], () => { actualRatio.value = undefined; });
function setVideoSize(video: HTMLVideoElement) {
  if (video.videoWidth && video.videoHeight) actualRatio.value = video.videoWidth / video.videoHeight;
}
function setPosterSize(event: Event) {
  const image = event.target as HTMLImageElement;
  if (!actualRatio.value && !videoAspectRatio(media.value) && image.parentElement?.classList.contains("hotspot-cover") && image.naturalHeight) {
    actualRatio.value = image.naturalWidth / image.naturalHeight;
  }
}
const key = useId();
const { activeVideoKey, activateVideo, deactivateVideo } = useActiveMediaController();
const interactive = ref(false);
const hoverCancelled = ref(false);
function loadVideoRenditions() {
  if (media.value && (canDiscoverXVideoRenditions(media.value) || (props.item.hasMoreMedia && requiresInspirationMediaStream(media.value)))) void load();
}
function play(clicked = false) {
  if (!clicked && hoverCancelled.value) return;
  hoverCancelled.value = false;
  interactive.value = clicked;
  loadVideoRenditions();
  activateVideo(key, () => { interactive.value = false; });
}
function cancelVideoLoad() {
  hoverCancelled.value = true;
  cancel();
}
function restartVideoLoad() {
  hoverCancelled.value = false;
  loadVideoRenditions();
}
watch([() => props.item.itemId, () => media.value?.mediaKey], () => {
  hoverCancelled.value = false;
  deactivateVideo(key);
});
onBeforeUnmount(() => deactivateVideo(key));
watch([() => props.hovered, () => props.item.itemId, () => media.value?.mediaKey], ([hovered], _, onCleanup) => {
  if (!hovered || !media.value) return;
  const timer = window.setTimeout(() => { if (activeVideoKey.value !== key) play(); }, 180);
  onCleanup(() => {
    window.clearTimeout(timer);
    if (!interactive.value) deactivateVideo(key);
  });
}, { immediate: true });
</script>

<template>
  <div class="inspiration-video-poster" :style="{ aspectRatio: actualRatio || videoAspectRatio(media) }" @load.capture="setPosterSize">
    <div v-if="activeVideoKey === key && media?.playbackMode === 'direct'" class="absolute inset-0"
      @pointerdown.capture="interactive = true" @keydown.capture="interactive = true" @click.stop @keydown.stop>
      <SubscriptionVideo :item-id="item.itemId" :media="media" :renditions="renditions" :poster="poster"
        :play-on-open="interactive" @pause="interactive = true"
        @cancel-load="cancelVideoLoad" @restart-load="restartVideoLoad"
        autoplay muted controls playsinline @dimensions="setVideoSize" />
    </div>
    <template v-else-if="activeVideoKey === key && media?.playbackMode === 'embed'">
      <iframe :src="media.playbackUrl" :title="item.title"
        allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture; web-share"
        allowfullscreen :aria-hidden="clickToPlay ? undefined : true" loading="eager" referrerpolicy="strict-origin-when-cross-origin"
        :tabindex="clickToPlay ? 0 : -1"></iframe>
    </template>
    <template v-else>
      <HotspotCover class="inspiration-subscription-cover inspiration-preview-cover" :cover-url="poster" :platform-logo-url="item.platformLogoSourceUrl || logo"
        :platform-name="item.platformName || item.channelName" :title="item.title" />
      <button v-if="media && (clickToPlay || media.playbackMode === 'direct')" type="button" class="absolute inset-0 cursor-pointer"
        :aria-label="`播放视频：${item.title}`" @click.stop="play(true)">
        <span class="inspiration-video-play"><Play aria-hidden="true" /></span>
      </button>
      <span v-else-if="media" class="inspiration-video-play"><Play aria-hidden="true" /></span>
    </template>
    <slot />
  </div>
</template>
