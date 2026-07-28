<script setup lang="ts">
import type { Component } from "vue";

import { AppCard } from "@/shared/ui";

type StickerSourceMode = {
  key: string;
  icon: Component;
  title: string;
  desc: string;
};

interface StickerSourceModePanelProps {
  modes?: StickerSourceMode[] | undefined;
  selectedMode?: string | undefined;
}

withDefaults(defineProps<StickerSourceModePanelProps>(), {
  modes: () => [],
  selectedMode: "hotspot",
});

const emit = defineEmits<{
  select: [key: string];
}>();
</script>

<template>
  <AppCard class="page-panel" :bordered="false" title="创作入口">
    <div class="sticker-mode-grid">
      <button
        v-for="item in modes"
        :key="item.key"
        type="button"
        class="sticker-mode-card"
        :class="{ active: selectedMode === item.key }"
        @click="emit('select', item.key)"
      >
        <component :is="item.icon" />
        <strong>{{ item.title }}</strong>
        <span>{{ item.desc }}</span>
      </button>
    </div>
  </AppCard>
</template>

<style scoped src="../styles/StickerSourceModePanel.css"></style>
