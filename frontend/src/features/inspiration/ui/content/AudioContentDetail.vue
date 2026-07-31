<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from "vue";
import { Music2 } from "lucide-vue-next";

import type { InspirationSubscriptionDetail } from "../../api";
import { subscriptionContentHasMedia, subscriptionContentMediaUrls } from "../../lib/subscription-content-sanitizer";
import { useActiveMediaController } from "../../model/useActiveMediaController";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const audioRefs = ref<HTMLAudioElement[]>([]);
const embeddedMediaUrls = computed(
  () => new Set(subscriptionContentMediaUrls(props.detail.contentBody, props.detail.contentFormat))
);
const contentHasAudio = computed(() =>
  subscriptionContentHasMedia(props.detail.contentBody, props.detail.contentFormat, "audio")
);
const audioItems = computed(() =>
  props.detail.media
    .filter((item) => item.type === "audio")
    .filter(
      (item) =>
        ![item.sourceUrl, item.playbackUrl]
          .map((value) => String(value || "").trim())
          .some((value) => value && embeddedMediaUrls.value.has(value))
    )
);
const audioCoverUrl = computed(() =>
  String(audioItems.value[0]?.posterUrl || props.detail.coverSourceUrl || "").trim()
);
const showAudioCover = computed(() =>
  audioCoverUrl.value ? !embeddedMediaUrls.value.has(audioCoverUrl.value) : !props.detail.contentBody
);
const { activateAudio, releaseAudio } = useActiveMediaController();

function setAudioRef(element: unknown) {
  if (element instanceof HTMLAudioElement && !audioRefs.value.includes(element)) {
    audioRefs.value.push(element);
  }
}

function onPlay(event: Event) {
  if (event.currentTarget instanceof HTMLAudioElement) {
    activateAudio(event.currentTarget);
  }
}

onBeforeUnmount(() => {
  audioRefs.value.forEach((audio) => releaseAudio(audio));
  audioRefs.value = [];
});
</script>

<template>
  <section class="inspiration-detail-audio">
    <SubscriptionContentBody :content="detail.contentBody" :fallback="detail.summary" :format="detail.contentFormat" />
    <div v-if="showAudioCover" class="inspiration-detail-audio-cover">
      <img v-if="audioCoverUrl" :src="audioCoverUrl" :alt="detail.title" referrerpolicy="no-referrer" />
      <Music2 v-else aria-hidden="true" />
    </div>
    <div v-for="audio in audioItems" :key="audio.mediaKey" class="inspiration-detail-audio-item">
      <audio
        v-if="audio.playbackAvailable"
        :ref="setAudioRef"
        :src="audio.playbackUrl || audio.sourceUrl"
        controls
        preload="none"
        @play="onPlay"
      ></audio>
      <span v-else>{{ audio.title || "该音频暂不支持站内播放" }}</span>
    </div>
    <span v-if="!audioItems.length && !contentHasAudio">该来源暂未提供可直接播放的音频地址。</span>
  </section>
</template>
