<script setup lang="ts">
import { FileText, Image } from "lucide-vue-next";

const emit = defineEmits<{
  "open-article": [];
}>();
</script>

<template>
  <aside class="sticker-entry-rail">
    <button type="button" class="sticker-entry-card" @click="emit('open-article')">
      <FileText />
      <strong>公众号文章</strong>
      <span>长文生成、编辑和排版</span>
    </button>
    <button type="button" class="sticker-entry-card active">
      <Image />
      <strong>公众号贴图</strong>
      <span>图片轮播加短配文</span>
    </button>
  </aside>
</template>

<style scoped src="../styles/StickerEntryRail.css"></style>
