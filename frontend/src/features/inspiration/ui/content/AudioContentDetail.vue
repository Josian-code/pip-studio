<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from "vue";
import { Music2 } from "lucide-vue-next";

import type { InspirationSubscriptionDetail } from "../../api";
import {
  renderSubscriptionContentHtml,
  resolveSubscriptionContentFormat,
  subscriptionContentHasMedia,
  subscriptionContentMediaUrls,
} from "../../lib/subscription-content-sanitizer";
import { useActiveMediaController } from "../../model/useActiveMediaController";
import SubscriptionContentBody from "./SubscriptionContentBody.vue";
import SubscriptionContentStatus from "./SubscriptionContentStatus.vue";

const props = withDefaults(defineProps<{
  bodyOnly?: boolean | undefined;
  detail: InspirationSubscriptionDetail;
}>(), {
  bodyOnly: false,
});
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
const playableAudioItems = computed(() =>
  audioItems.value.filter((item) =>
    item.playbackAvailable && item.playbackMode === "direct" && Boolean(String(item.playbackUrl || item.sourceUrl || "").trim())
  )
);
const unavailableAudioItems = computed(() =>
  audioItems.value.filter((item) => !playableAudioItems.value.some((playable) => playable.mediaKey === item.mediaKey))
);
const audioCoverUrl = computed(() =>
  String(audioItems.value[0]?.posterUrl || props.detail.coverSourceUrl || "").trim()
);
const showAudioCover = computed(() =>
  playableAudioItems.value.length > 0
    && audioCoverUrl.value
    ? !embeddedMediaUrls.value.has(audioCoverUrl.value)
    : false
);
const hasVisibleBody = computed(() => {
  const content = String(props.detail.contentBody || "").trim();
  if (renderSubscriptionContentHtml(content, props.detail.contentFormat)) return true;
  if (resolveSubscriptionContentFormat(content, props.detail.contentFormat) === "text" && content) return true;
  return !props.bodyOnly && Boolean(String(props.detail.summary || "").trim());
});
const showStandaloneAudioFallback = computed(() =>
  unavailableAudioItems.value.length > 0
    && playableAudioItems.value.length === 0
    && !hasVisibleBody.value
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
  <SubscriptionContentStatus
    v-if="showStandaloneAudioFallback"
    class="inspiration-detail-audio-fallback"
    message="该音频暂不支持站内播放，可通过查看原文访问来源页面。"
    :retryable="false"
    status="unavailable"
  />
  <section v-else class="inspiration-detail-audio">
    <SubscriptionContentBody
      :content="detail.contentBody"
      :fallback="bodyOnly ? '' : detail.summary"
      :format="detail.contentFormat"
    />
    <div v-if="showAudioCover" class="inspiration-detail-audio-cover">
      <img v-if="audioCoverUrl" :src="audioCoverUrl" :alt="detail.title" referrerpolicy="no-referrer" />
      <Music2 v-else aria-hidden="true" />
    </div>
    <div v-for="audio in playableAudioItems" :key="audio.mediaKey" class="inspiration-detail-audio-item">
      <audio
        :ref="setAudioRef"
        :src="audio.playbackUrl || audio.sourceUrl"
        controls
        preload="none"
        @play="onPlay"
      ></audio>
    </div>
    <SubscriptionContentStatus
      v-if="unavailableAudioItems.length"
      class="inspiration-detail-audio-fallback"
      message="该音频暂不支持站内播放，可通过查看原文访问来源页面。"
      :retryable="false"
      status="unavailable"
    />
    <span v-if="!audioItems.length && !contentHasAudio && !hasVisibleBody">该来源暂未提供可直接播放的音频地址。</span>
  </section>
</template>
