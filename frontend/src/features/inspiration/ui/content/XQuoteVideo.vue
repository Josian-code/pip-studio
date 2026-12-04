<script setup lang="ts">
import { ref, shallowRef } from "vue";
import type { InspirationMedia } from "../../api";
import SubscriptionVideo from "./SubscriptionVideo.vue";
import VideoLoadingCancel from "./VideoLoadingCancel.vue";
import videoControlStyles from "./subscription-video-controls.css?inline";

defineProps<{ quoteId: string; media: InspirationMedia; renditions: InspirationMedia[] }>();
const emit = defineEmits<{ cancel: []; dimensions: [video: HTMLVideoElement] }>();
const target = shallowRef<HTMLElement>();
const failed = ref(false);
// The video inherits this document's referrer policy.
const player = `<!doctype html><meta name="referrer" content="no-referrer"><style>html,body,video{margin:0;width:100%;height:100%;display:block;background:black}video{object-fit:contain}${videoControlStyles}</style><body></body>`;
function frameLoaded(event: Event) {
  target.value = (event.currentTarget as HTMLIFrameElement).contentDocument?.body;
}
</script>

<template>
  <iframe v-show="!failed" title="引用视频" :srcdoc="player" sandbox="allow-same-origin allow-downloads"
    allow="autoplay; fullscreen; picture-in-picture" allowfullscreen @load="frameLoaded"></iframe>
  <VideoLoadingCancel v-if="!target && !failed" @cancel="emit('cancel')" />
  <SubscriptionVideo v-if="target" :quote-id="quoteId" :video-target="target" :media="media" :renditions="renditions"
    autoplay play-on-open controls playsinline aria-label="引用视频"
    @error="failed = true" @dimensions="emit('dimensions', $event)" />
  <button v-if="failed" type="button" @click="emit('cancel')">返回封面</button>
</template>
