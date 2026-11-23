<script setup lang="ts">
import { LoaderCircle, X } from "lucide-vue-next";
defineEmits<{ cancel: [] }>();
</script>

<template>
  <div class="pointer-events-none absolute inset-0 grid place-items-center">
    <button type="button" class="video-loading-cancel" aria-label="取消加载视频" title="取消加载视频" @click.stop="$emit('cancel')">
      <LoaderCircle class="absolute inset-1 size-10 motion-safe:animate-spin" aria-hidden="true" />
      <X class="absolute inset-3.5 size-5" aria-hidden="true" />
    </button>
  </div>
</template>

<style scoped>
button.video-loading-cancel {
  position: relative;
  pointer-events: auto;
  align-self: center;
  width: 48px;
  height: 48px;
  border-radius: 50%;
  color: white;
  background: rgb(0 0 0 / 82%);
}
</style>
