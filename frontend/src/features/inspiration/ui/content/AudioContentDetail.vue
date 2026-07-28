<script setup lang="ts">
import { computed, onBeforeUnmount, ref } from "vue";
import { Music2 } from "lucide-vue-next";

import type { InspirationSubscriptionDetail } from "../../api";
import { useActiveMediaController } from "../../model/useActiveMediaController";

const props = defineProps<{ detail: InspirationSubscriptionDetail }>();
const audioRef = ref<HTMLAudioElement | null>(null);
const audio = computed(() => props.detail.media.find((item) => item.type === "audio"));
const { activateAudio, releaseAudio } = useActiveMediaController();

function onPlay() {
  if (audioRef.value) activateAudio(audioRef.value);
}

onBeforeUnmount(() => {
  if (audioRef.value) releaseAudio(audioRef.value);
});
</script>

<template>
  <section class="inspiration-detail-audio">
    <div class="inspiration-detail-audio-cover">
      <img
        v-if="audio?.posterUrl || detail.coverSourceUrl"
        :src="audio?.posterUrl || detail.coverSourceUrl"
        :alt="detail.title"
        referrerpolicy="no-referrer"
      />
      <Music2 v-else aria-hidden="true" />
    </div>
    <p>{{ detail.summary || detail.author || "暂无节目简介" }}</p>
    <audio
      v-if="audio?.playbackAvailable"
      ref="audioRef"
      :src="audio.playbackUrl || audio.sourceUrl"
      controls
      preload="none"
      @play="onPlay"
    ></audio>
    <span v-else>该来源暂未提供可直接播放的音频地址。</span>
  </section>
</template>
