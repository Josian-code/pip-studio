<script setup lang="ts">
import { ref } from "vue";
import VideoLoadingCancel from "./VideoLoadingCancel.vue";

const props = defineProps<{ src: string }>();
const emit = defineEmits<{ cancel: []; dimensions: [video: HTMLVideoElement] }>();
const loading = ref(true);
const failed = ref(false);
// A video element has no referrerPolicy. Scope the policy to its own document.
const player = '<!doctype html><meta name="referrer" content="no-referrer"><style>html,body,video{margin:0;width:100%;height:100%;display:block;background:black}</style><video controls playsinline aria-label="引用视频"></video>';

function start(event: Event) {
  const video = (event.currentTarget as HTMLIFrameElement).contentDocument?.querySelector("video");
  if (!video) return;
  video.onresize = () => emit("dimensions", video);
  video.oncanplay = () => { loading.value = false; };
  video.onerror = () => { failed.value = true; };
  video.src = props.src;
  void video.play().catch(() => { loading.value = false; });
}
</script>

<template>
  <iframe v-if="!failed" title="引用视频" :srcdoc="player" sandbox="allow-same-origin"
    :class="{ invisible: loading }"
    allow="autoplay; fullscreen; picture-in-picture" allowfullscreen @load="start"></iframe>
  <p v-else role="status" class="inspiration-social-gallery-media-status">视频加载失败。</p>
  <VideoLoadingCancel v-if="loading && !failed" @cancel="$emit('cancel')" />
  <button v-if="failed" type="button" @click="$emit('cancel')">返回封面</button>
</template>
