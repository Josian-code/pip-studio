<script setup lang="ts">
import { computed, onBeforeUnmount, ref, useId, watch } from "vue";
import { LoaderCircle, Play } from "lucide-vue-next";

import type { InspirationSubscriptionItem } from "../../api";
import { requiresInspirationMediaStream } from "../../api/subscription.api";
import HotspotCover from "../../hotspot/ui/HotspotCover.vue";
import { inspirationMediaPosterUrl, inspirationMediaUrl } from "../../model/feed-presentation";
import { useActiveMediaController } from "../../model/useActiveMediaController";
import SubscriptionVideo from "../content/SubscriptionVideo.vue";

const props = defineProps<{ item: InspirationSubscriptionItem; hovered?: boolean; clickToPlay?: boolean; logo?: string | undefined }>();
const media = computed(() => props.item.mediaPreview?.find(m => m.type === "video" && m.playbackAvailable &&
  (!requiresInspirationMediaStream(m) || /^[1-9]\d*$/.test(String(props.item.itemId))) &&
  (m.playbackMode === "direct" ? (m.playbackUrl || m.sourceUrl) : m.playbackMode === "embed" && m.playbackUrl)));
const poster = computed(() => props.item.coverSourceUrl || inspirationMediaPosterUrl(props.item, "video") || inspirationMediaUrl(props.item, "image"));
const key = useId();
const { activeVideoKey, activateVideo, deactivateVideo } = useActiveMediaController();
const embedReady = ref(false);
function play() {
  activateVideo(key, () => { embedReady.value = false; });
}
watch([() => props.item.itemId, () => media.value?.mediaKey], () => deactivateVideo(key));
onBeforeUnmount(() => deactivateVideo(key));
watch([() => props.hovered, () => props.item.itemId, media], ([hovered], _, onCleanup) => {
  if (!hovered || !media.value) return;
  embedReady.value = false;
  const timer = window.setTimeout(play, 180);
  onCleanup(() => {
    window.clearTimeout(timer);
    deactivateVideo(key);
  });
}, { immediate: true });
</script>

<template>
  <div class="inspiration-video-poster">
    <SubscriptionVideo v-if="activeVideoKey === key && media?.playbackMode === 'direct'"
      :item-id="item.itemId" :media="media" :poster="poster" autoplay muted :loop="!clickToPlay" :controls="clickToPlay" playsinline />
    <template v-else-if="activeVideoKey === key && media?.playbackMode === 'embed'">
      <iframe :src="media.playbackUrl" :title="item.title" @load="embedReady = true"
        allow="accelerometer; autoplay; encrypted-media; gyroscope; picture-in-picture; web-share"
        allowfullscreen :aria-hidden="clickToPlay ? undefined : true" loading="eager" referrerpolicy="strict-origin-when-cross-origin"
        :tabindex="clickToPlay ? 0 : -1"></iframe>
      <span v-if="!clickToPlay && !embedReady" class="pointer-events-none absolute inset-0 grid place-items-center" role="status" aria-label="视频加载中">
        <LoaderCircle class="size-8 rounded-full bg-black/60 p-1.5 text-white motion-safe:animate-spin" aria-hidden="true" />
      </span>
    </template>
    <template v-else>
      <HotspotCover class="inspiration-subscription-cover inspiration-preview-cover" :cover-url="poster" :platform-logo-url="item.platformLogoSourceUrl || logo"
        :platform-name="item.platformName || item.channelName" :title="item.title" />
      <button v-if="media && clickToPlay" type="button" class="absolute inset-0 cursor-pointer"
        :aria-label="`播放视频：${item.title}`" @click="play">
        <span class="inspiration-video-play"><Play aria-hidden="true" /></span>
      </button>
      <span v-else-if="media" class="inspiration-video-play"><Play aria-hidden="true" /></span>
    </template>
    <slot />
  </div>
</template>
