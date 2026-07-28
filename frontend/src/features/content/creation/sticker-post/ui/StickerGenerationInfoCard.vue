<script setup lang="ts">
import { AppCard } from "@/shared/ui";

type GenerationInfoItem = {
  label: string;
  value: string;
};

interface StickerGenerationInfoCardProps {
  items?: GenerationInfoItem[] | undefined;
}

withDefaults(defineProps<StickerGenerationInfoCardProps>(), {
  items: () => [],
});
</script>

<template>
  <AppCard class="page-panel sticker-generation-panel" :bordered="false" title="当前生成信息">
    <div class="sticker-generation-grid">
      <div v-for="item in items" :key="item.label" class="sticker-generation-item">
        <span>{{ item.label }}</span>
        <strong :title="item.value">{{ item.value }}</strong>
      </div>
    </div>
  </AppCard>
</template>

<style scoped src="../styles/StickerGenerationInfoCard.css"></style>
