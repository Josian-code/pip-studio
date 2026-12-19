<script setup lang="ts">
import { onBeforeUnmount, ref } from "vue";
import { useActiveMediaController } from "../../model/useActiveMediaController";

defineProps<{ src: string; title: string }>();
const player = ref<HTMLAudioElement | null>(null);
const { activateAudio, releaseAudio } = useActiveMediaController();

function play() {
  if (player.value) activateAudio(player.value);
}

onBeforeUnmount(() => {
  if (!player.value) return;
  player.value.pause();
  releaseAudio(player.value);
});
</script>

<template>
  <audio
    ref="player"
    class="h-9 w-full min-w-0"
    :aria-label="title"
    :src="src"
    controls
    preload="none"
    @click.stop
    @keydown.stop
    @play="play"
  ></audio>
</template>
