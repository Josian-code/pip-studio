<script setup lang="ts">
import { X } from "lucide-vue-next";
defineEmits<{ cancel: [] }>();
</script>

<template>
  <button type="button" class="video-loading-cancel" aria-label="取消加载视频" title="取消加载视频" @click.stop="$emit('cancel')">
    <X :size="18" aria-hidden="true" />
  </button>
</template>

<style scoped>
button.video-loading-cancel {
  position: absolute;
  top: 50%;
  left: 50%;
  z-index: 1;
  transform: translate(-50%, -50%);
  display: grid;
  place-items: center;
  width: 32px;
  height: 32px;
  color: white;
  background: rgb(0 0 0 / 55%);
  border: 0;
  border-radius: 50%;
  cursor: pointer;
}
</style>
